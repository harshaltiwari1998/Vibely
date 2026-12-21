import { Injectable, NotFoundException } from "@nestjs/common";
import { PrismaService } from "../../database/prisma.service";
import { WalletService } from "../wallet/wallet.service";
import { LevelsService } from "../levels/levels.service";
import { createLogger } from "@vibely/shared";

const logger = createLogger("ReferralsService");

const REFERRER_BONUS = 100;
const REFEREE_BONUS = 50;

@Injectable()
export class ReferralsService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly wallet: WalletService,
    private readonly levels: LevelsService,
  ) {}

  private codeFor(userId: string): string {
    return userId.replace(/-/g, "").slice(0, 8).toUpperCase();
  }

  async getMyReferralInfo(userId: string) {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: { referralCode: true },
    });
    if (!user) {
      throw new NotFoundException("User not found");
    }

    let code = user.referralCode;
    if (!code) {
      code = this.codeFor(userId);
      await this.prisma.user.update({ where: { id: userId }, data: { referralCode: code } });
    }

    const [invitedCount, earnedAgg] = await Promise.all([
      this.prisma.user.count({ where: { referredById: userId } }),
      this.prisma.coinTransaction.aggregate({
        where: { userId, type: "REFERRAL_BONUS" },
        _sum: { amount: true },
      }),
    ]);

    return {
      code,
      invitedCount,
      totalEarned: earnedAgg._sum.amount ?? 0,
      referrerBonus: REFERRER_BONUS,
      refereeBonus: REFEREE_BONUS,
    };
  }

  /**
   * Called right after a new user registers with a referral code. Invalid or
   * self-referral codes are ignored rather than failing registration.
   */
  async applyReferral(newUserId: string, code: string): Promise<void> {
    const referrer = await this.prisma.user.findUnique({
      where: { referralCode: code.toUpperCase() },
      select: { id: true, status: true },
    });
    if (!referrer || referrer.id === newUserId || referrer.status !== "ACTIVE") {
      return;
    }

    // Atomically link referrer only once; do not mint free coins until the
    // referee has verified their account to curb referral-farming abuse.
    const claimed = await this.prisma.user.updateMany({
      where: { id: newUserId, referredById: null },
      data: { referredById: referrer.id },
    });
    if (claimed.count === 0) {
      return;
    }

    logger.info("Referral linked (pending verification)", { referrerId: referrer.id, newUserId });
  }

  /**
   * Releases referral bonuses once the referred user verifies their email,
   * guarded so bonuses can never be paid twice.
   */
  async rewardVerifiedReferral(userId: string): Promise<void> {
    const user = await this.prisma.user.findUnique({
      where: { id: userId },
      select: { id: true, referredById: true, emailVerified: true },
    });
    if (!user?.referredById || !user.emailVerified) {
      return;
    }

    const refKey = `referral:${userId}`;
    const alreadyPaid = await this.prisma.coinTransaction.findFirst({
      where: { userId: user.referredById, type: "REFERRAL_BONUS", reference: refKey },
    });
    if (alreadyPaid) {
      return;
    }

    const dailyCap = 10;
    const since = new Date(Date.now() - 24 * 60 * 60 * 1000);
    const recentCount = await this.prisma.coinTransaction.count({
      where: { userId: user.referredById, type: "REFERRAL_BONUS", createdAt: { gte: since } },
    });
    if (recentCount >= dailyCap) {
      logger.warn("Referrer daily referral bonus cap reached", { referrerId: user.referredById });
      return;
    }

    await this.prisma.$transaction(async (tx) => {
      await this.wallet.addCoins(user.referredById!, REFERRER_BONUS, "REFERRAL_BONUS", refKey, tx);
      await this.wallet.addCoins(userId, REFEREE_BONUS, "REFERRAL_BONUS", `referral:${user.referredById}`, tx);
    });
    await Promise.all([this.levels.awardXp(user.referredById, 25), this.levels.awardXp(userId, 10)]);
    logger.info("Referral bonus rewarded", { referrerId: user.referredById, newUserId: userId });
  }
}
