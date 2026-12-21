import { forwardRef, Inject, Injectable, NotFoundException, BadRequestException, ForbiddenException } from "@nestjs/common";
import { PrismaService } from "../../database/prisma.service";
import { RealtimeGateway } from "../../realtime/realtime.gateway";
import { RealtimeEvent } from "@vibely/types";
import { Prisma, TransactionType } from "@prisma/client";
import { createLogger } from "@vibely/shared";

const logger = createLogger("WalletService");

type DbClient = PrismaService | Prisma.TransactionClient;

function assertPositiveInteger(amount: number, label = "Amount") {
  if (!Number.isInteger(amount) || amount <= 0) {
    throw new BadRequestException(`${label} must be a positive integer`);
  }
}

@Injectable()
export class WalletService {
  constructor(
    private readonly prisma: PrismaService,
    @Inject(forwardRef(() => RealtimeGateway)) private readonly gateway: RealtimeGateway,
  ) {}

  async getBalance(userId: string) {
    const wallet = await this.prisma.wallet.findUnique({
      where: { userId },
    });
    if (!wallet) {
      const created = await this.prisma.wallet.create({
        data: { userId, balance: 0 },
      });
      return { balance: created.balance };
    }
    return { balance: wallet.balance };
  }

  async getBeans(userId: string) {
    const wallet = await this.ensureWallet(userId);
    return { beans: wallet.beans };
  }

  async addBeans(userId: string, amount: number, tx?: Prisma.TransactionClient) {
    if (amount === 0) {
      return this.getBeans(userId);
    }
    assertPositiveInteger(amount, "Beans amount");
    const db: DbClient = tx ?? this.prisma;
    await this.ensureWallet(userId, db);
    const updated = await db.wallet.update({
      where: { userId },
      data: { beans: { increment: amount } },
    });
    return { beans: updated.beans };
  }

  async deductBeans(userId: string, amount: number, tx?: Prisma.TransactionClient) {
    assertPositiveInteger(amount, "Beans amount");
    const db: DbClient = tx ?? this.prisma;
    await this.ensureWallet(userId, db);
    const res = await db.wallet.updateMany({
      where: { userId, beans: { gte: amount } },
      data: { beans: { decrement: amount } },
    });
    if (res.count === 0) {
      throw new BadRequestException("Insufficient beans");
    }
    const updated = await db.wallet.findUniqueOrThrow({ where: { userId } });
    return { beans: updated.beans };
  }

  async getTransactions(userId: string) {
    const transactions = await this.prisma.coinTransaction.findMany({
      where: { userId },
      orderBy: { createdAt: "desc" },
      take: 100,
    });
    return { items: transactions, total: transactions.length };
  }

  async addCoins(
    userId: string,
    amount: number,
    type: TransactionType = "PURCHASE",
    reference?: string,
    tx?: Prisma.TransactionClient,
  ) {
    assertPositiveInteger(amount);

    const run = async (db: Prisma.TransactionClient) => {
      await this.ensureWallet(userId, db);
      const updated = await db.wallet.update({
        where: { userId },
        data: { balance: { increment: amount } },
      });
      const balanceBefore = updated.balance - amount;

      const transaction = await db.coinTransaction.create({
        data: {
          userId,
          type,
          amount,
          balanceBefore,
          balanceAfter: updated.balance,
          reference: reference ?? null,
        },
      });

      return { wallet: updated, transaction };
    };

    const result = tx ? await run(tx) : await this.prisma.$transaction(run);
    logger.info("Coins added", { userId, amount, balanceAfter: result.wallet.balance });
    return result;
  }

  async deductCoins(
    userId: string,
    amount: number,
    type: TransactionType = "GIFT_SENT",
    reference?: string,
    tx?: Prisma.TransactionClient,
  ) {
    assertPositiveInteger(amount);

    const run = async (db: Prisma.TransactionClient) => {
      const existing = await db.wallet.findUnique({ where: { userId } });
      if (!existing) {
        throw new NotFoundException("Wallet not found");
      }

      const res = await db.wallet.updateMany({
        where: { userId, balance: { gte: amount } },
        data: { balance: { decrement: amount } },
      });
      if (res.count === 0) {
        throw new BadRequestException("Insufficient balance");
      }

      const updated = await db.wallet.findUniqueOrThrow({ where: { userId } });
      const balanceBefore = updated.balance + amount;

      const transaction = await db.coinTransaction.create({
        data: {
          userId,
          type,
          amount: -amount,
          balanceBefore,
          balanceAfter: updated.balance,
          reference: reference ?? null,
        },
      });

      return { wallet: updated, transaction };
    };

    const result = tx ? await run(tx) : await this.prisma.$transaction(run);
    logger.info("Coins deducted", { userId, amount, balanceAfter: result.wallet.balance });
    return result;
  }

  async sendGiftCoins(senderId: string, receiverId: string, amount: number, giftId?: string) {
    if (senderId === receiverId) {
      throw new BadRequestException("Cannot send gift to yourself");
    }
    assertPositiveInteger(amount, "Gift amount");

    const result = await this.prisma.$transaction(async (tx) => {
      await this.ensureWallet(receiverId, tx);

      const senderExists = await tx.wallet.findUnique({ where: { userId: senderId } });
      if (!senderExists) {
        throw new NotFoundException("Sender wallet not found");
      }

      const debited = await tx.wallet.updateMany({
        where: { userId: senderId, balance: { gte: amount } },
        data: { balance: { decrement: amount } },
      });
      if (debited.count === 0) {
        throw new BadRequestException("Insufficient balance");
      }

      const updatedSender = await tx.wallet.findUniqueOrThrow({ where: { userId: senderId } });
      const updatedReceiver = await tx.wallet.update({
        where: { userId: receiverId },
        data: { balance: { increment: amount } },
      });

      const senderTransaction = await tx.coinTransaction.create({
        data: {
          userId: senderId,
          type: "GIFT_SENT",
          amount: -amount,
          balanceBefore: updatedSender.balance + amount,
          balanceAfter: updatedSender.balance,
          reference: giftId,
        },
      });

      const receiverTransaction = await tx.coinTransaction.create({
        data: {
          userId: receiverId,
          type: "GIFT_RECEIVED",
          amount,
          balanceBefore: updatedReceiver.balance - amount,
          balanceAfter: updatedReceiver.balance,
          reference: giftId,
        },
      });

      return { senderWallet: updatedSender, receiverWallet: updatedReceiver, senderTransaction, receiverTransaction };
    });

    logger.info("Gift coins transferred", { senderId, receiverId, amount });
    return result;
  }

  async adminAdjust(userId: string, amount: number, reason: string) {
    if (!Number.isInteger(amount) || amount === 0) {
      throw new BadRequestException("Adjustment amount must be a non-zero integer");
    }

    const result = await this.prisma.$transaction(async (tx) => {
      await this.ensureWallet(userId, tx);

      if (amount < 0) {
        const dec = Math.abs(amount);
        const res = await tx.wallet.updateMany({
          where: { userId, balance: { gte: dec } },
          data: { balance: { decrement: dec } },
        });
        if (res.count === 0) {
          throw new BadRequestException("Insufficient balance for negative adjustment");
        }
      } else {
        await tx.wallet.update({
          where: { userId },
          data: { balance: { increment: amount } },
        });
      }

      const updated = await tx.wallet.findUniqueOrThrow({ where: { userId } });
      const balanceBefore = updated.balance - amount;

      const transaction = await tx.coinTransaction.create({
        data: {
          userId,
          type: "ADMIN_ADJUSTMENT",
          amount,
          balanceBefore,
          balanceAfter: updated.balance,
          reference: reason,
        },
      });

      return { wallet: updated, transaction };
    });

    logger.warn("Admin coin adjustment", { userId, amount, reason });
    return result;
  }

  private async ensureWallet(userId: string, db: DbClient = this.prisma) {
    return db.wallet.upsert({
      where: { userId },
      create: { userId, balance: 0 },
      update: {},
    });
  }
}
