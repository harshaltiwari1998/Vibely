import { Injectable, NotFoundException, BadRequestException, ForbiddenException } from "@nestjs/common";
import { PrismaService } from "../../database/prisma.service";
import { WalletService } from "../wallet/wallet.service";
import { RequestWithdrawalDto } from "@vibely/types";
import { WithdrawalStatus } from "@prisma/client";
import { createLogger } from "@vibely/shared";

const logger = createLogger("WithdrawalsService");

/** Hosts earn beans from priced calls/gifts and cash them out at this rate. */
export const BEANS_PER_INR = 100;
export const MIN_WITHDRAWAL_BEANS = 10000;

const VALID_ACTIONS = new Set(["APPROVE", "REJECT", "MARK_PAID"]);

@Injectable()
export class WithdrawalsService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly wallet: WalletService,
  ) {}

  async requestWithdrawal(userId: string, dto: RequestWithdrawalDto) {
    if (!Number.isInteger(dto.beansAmount) || dto.beansAmount < MIN_WITHDRAWAL_BEANS) {
      throw new BadRequestException(`Minimum withdrawal is ${MIN_WITHDRAWAL_BEANS} beans`);
    }
    const upiId = dto.upiId?.trim();
    if (!upiId || !/^[\w.-]+@[\w.-]+$/.test(upiId)) {
      throw new BadRequestException("A valid UPI ID is required");
    }

    const user = await this.prisma.user.findUnique({ where: { id: userId }, select: { status: true } });
    if (!user || user.status !== "ACTIVE") {
      throw new ForbiddenException("Account is not eligible for withdrawals");
    }

    const payoutInr = Math.floor(dto.beansAmount / BEANS_PER_INR);

    const request = await this.prisma.$transaction(async (tx) => {
      const pending = await tx.withdrawalRequest.findFirst({
        where: { userId, status: "PENDING" },
      });
      if (pending) throw new BadRequestException("You already have a pending withdrawal request");

      // Escrow beans atomically with request creation so concurrent requests
      // cannot double-spend or burn beans on a failed insert.
      await this.wallet.deductBeans(userId, dto.beansAmount, tx);

      return tx.withdrawalRequest.create({
        data: { userId, beansAmount: dto.beansAmount, payoutInr, upiId, status: "PENDING" },
      });
    });

    logger.info("Withdrawal requested", { userId, beansAmount: dto.beansAmount, payoutInr });
    return request;
  }

  async listMine(userId: string) {
    const items = await this.prisma.withdrawalRequest.findMany({
      where: { userId },
      orderBy: { requestedAt: "desc" },
    });
    return { items, total: items.length };
  }

  async adminList(status?: string) {
    const validStatuses = new Set<string>(["PENDING", "APPROVED", "REJECTED", "PAID"]);
    if (status && !validStatuses.has(status)) {
      throw new BadRequestException("Invalid withdrawal status filter");
    }
    const items = await this.prisma.withdrawalRequest.findMany({
      where: status ? { status: status as WithdrawalStatus } : undefined,
      orderBy: { requestedAt: "desc" },
      take: 100,
      include: { user: { select: { id: true, username: true, email: true } } },
    });
    return { items, total: items.length };
  }

  async review(id: string, adminId: string, action: "APPROVE" | "REJECT" | "MARK_PAID", note?: string) {
    if (!VALID_ACTIONS.has(action)) {
      throw new BadRequestException("Invalid withdrawal review action");
    }

    const request = await this.prisma.withdrawalRequest.findUnique({ where: { id } });
    if (!request) throw new NotFoundException("Withdrawal request not found");

    if (action === "APPROVE") {
      const res = await this.prisma.withdrawalRequest.updateMany({
        where: { id, status: "PENDING" },
        data: { status: "APPROVED", reviewedById: adminId, reviewNote: note, reviewedAt: new Date() },
      });
      if (res.count === 0) throw new BadRequestException("Only pending requests can be approved");
      logger.info("Withdrawal approved", { id, adminId });
      return this.prisma.withdrawalRequest.findUniqueOrThrow({ where: { id } });
    }

    if (action === "REJECT") {
      const updated = await this.prisma.$transaction(async (tx) => {
        const res = await tx.withdrawalRequest.updateMany({
          where: { id, status: "PENDING" },
          data: { status: "REJECTED", reviewedById: adminId, reviewNote: note, reviewedAt: new Date() },
        });
        if (res.count === 0) throw new BadRequestException("Only pending requests can be rejected");
        await this.wallet.addBeans(request.userId, request.beansAmount, tx);
        return tx.withdrawalRequest.findUniqueOrThrow({ where: { id } });
      });
      logger.warn("Withdrawal rejected and beans refunded", { id, adminId, beansAmount: request.beansAmount });
      return updated;
    }

    const res = await this.prisma.withdrawalRequest.updateMany({
      where: { id, status: "APPROVED" },
      data: { status: "PAID", reviewedById: adminId, reviewNote: note ?? request.reviewNote, reviewedAt: new Date() },
    });
    if (res.count === 0) throw new BadRequestException("Only approved requests can be marked paid");
    logger.info("Withdrawal marked paid", { id, adminId });
    return this.prisma.withdrawalRequest.findUniqueOrThrow({ where: { id } });
  }
}
