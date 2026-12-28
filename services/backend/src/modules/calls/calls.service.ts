import { forwardRef, Inject, Injectable, NotFoundException, BadRequestException, ForbiddenException } from "@nestjs/common";
import { ConfigService } from "@nestjs/config";
import { PrismaService } from "../../database/prisma.service";
import { RedisService } from "../../cache/redis.service";
import { RealtimeGateway } from "../../realtime/realtime.gateway";
import { RealtimeEvent } from "@vibely/types";
import { createLogger } from "@vibely/shared";
import { LevelsService } from "../levels/levels.service";
import { WalletService } from "../wallet/wallet.service";

const logger = createLogger("CallsService");

/** Minimum call length, in seconds, before either participant earns XP for it. */
const MIN_XP_CALL_DURATION_SECONDS = 30;

@Injectable()
export class CallsService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly redis: RedisService,
    private readonly levels: LevelsService,
    private readonly wallet: WalletService,
    @Inject(forwardRef(() => RealtimeGateway)) private readonly gateway: RealtimeGateway,
    private readonly config: ConfigService,
  ) {}

  async initiate(initiatorId: string, receiverId: string, matchId?: string) {
    if (initiatorId === receiverId) {
      throw new BadRequestException("Cannot call yourself");
    }

    const receiver = await this.prisma.user.findUnique({
      where: { id: receiverId },
      include: { profile: true },
    });
    if (!receiver) throw new NotFoundException("Receiver not found");
    if (receiver.status === "BANNED" || receiver.status === "SUSPENDED" || receiver.status === "RESTRICTED") {
      throw new ForbiddenException("Receiver is unavailable");
    }
    if (receiver.profile?.onlineStatus === "IN_CALL" || receiver.profile?.onlineStatus === "BUSY") {
      throw new BadRequestException("Receiver is busy");
    }

    const initiatorBlock = await this.prisma.block.findFirst({
      where: { blockerId: initiatorId, blockedId: receiverId },
    });
    if (initiatorBlock) throw new ForbiddenException("You have blocked this user");

    const receiverBlock = await this.prisma.block.findFirst({
      where: { blockerId: receiverId, blockedId: initiatorId },
    });
    if (receiverBlock) throw new ForbiddenException("User has blocked you");

    const existingActive = await this.prisma.call.findFirst({
      where: {
        OR: [
          { initiatorId, status: { in: ["INITIATED", "RINGING", "ACTIVE"] } },
          { receiverId, status: { in: ["INITIATED", "RINGING", "ACTIVE"] } },
        ],
      },
    });
    if (existingActive) {
      throw new BadRequestException("Already in an active call");
    }

    const call = await this.prisma.call.create({
      data: {
        initiatorId,
        receiverId,
        matchId: matchId ?? null,
        status: "RINGING",
        type: "VIDEO",
      },
      include: {
        initiator: { select: { id: true, username: true, avatarUrl: true } },
        receiver: { select: { id: true, username: true, avatarUrl: true } },
      },
    });

    await this.prisma.callParticipant.create({
      data: { callId: call.id, userId: initiatorId },
    });
    await this.prisma.callParticipant.create({
      data: { callId: call.id, userId: receiverId },
    });

    this.gateway.server.to(receiverId).emit(RealtimeEvent.CallStarted, {
      callId: call.id,
      initiatorId,
      receiverId,
      type: "VIDEO",
    });

    logger.info("Call initiated", { callId: call.id, initiatorId, receiverId });
    return call;
  }

  async acceptCall(callId: string, userId: string) {
    const call = await this.prisma.call.findUnique({
      where: { id: callId },
      include: { participants: true },
    });
    if (!call) throw new NotFoundException("Call not found");
    if (call.status !== "RINGING") throw new BadRequestException("Call not ringing");

    const isParticipant = call.participants.some((p) => p.userId === userId);
    if (!isParticipant) throw new ForbiddenException("Not a participant");

    const updated = await this.prisma.call.update({
      where: { id: callId },
      data: { status: "ACTIVE", startedAt: new Date() },
    });

    await this.prisma.callParticipant.updateMany({
      where: { callId, userId, leftAt: null },
      data: { joinedAt: new Date() },
    });

    this.gateway.server.to(call.initiatorId).to(call.receiverId).emit(RealtimeEvent.CallReady, { callId });
    return updated;
  }

  async endCall(callId: string, userId: string, reason?: string) {
    const call = await this.prisma.call.findUnique({
      where: { id: callId },
    });
    if (!call) throw new NotFoundException("Call not found");
    if (call.initiatorId !== userId && call.receiverId !== userId) {
      throw new ForbiddenException("Not a participant in this call");
    }

    const endedAt = new Date();
    const wasActive = call.status === "ACTIVE";
    const durationSeconds = wasActive
      ? Math.max(0, Math.floor((endedAt.getTime() - call.startedAt.getTime()) / 1000))
      : 0;

    // Atomically claim the transition to ENDED so concurrent/replayed calls
    // cannot double-bill the caller, double-grant beans, or double-award XP.
    const claimed = await this.prisma.call.updateMany({
      where: { id: callId, status: { in: ["INITIATED", "RINGING", "ACTIVE"] } },
      data: {
        status: "ENDED",
        endedAt,
        durationSeconds,
        endReason: reason ?? "ended",
      },
    });
    if (claimed.count === 0) {
      return this.prisma.call.findUniqueOrThrow({ where: { id: callId } });
    }

    const updated = await this.prisma.call.findUniqueOrThrow({ where: { id: callId } });

    await this.prisma.callParticipant.updateMany({
      where: { callId, userId, leftAt: null },
      data: { leftAt: endedAt },
    });

    if (wasActive && durationSeconds >= MIN_XP_CALL_DURATION_SECONDS) {
      await Promise.all([this.levels.awardXp(call.initiatorId, 15), this.levels.awardXp(call.receiverId, 15)]);
    }

    // Random-match calls already cost a flat fee to start (see matching.service.ts);
    // only bill per-minute for direct calls that were actually accepted.
    if (wasActive && !call.matchId && durationSeconds >= MIN_XP_CALL_DURATION_SECONDS) {
      await this.billDirectCall(call.initiatorId, call.receiverId, callId, durationSeconds);
    }

    this.gateway.server.to(call.initiatorId).to(call.receiverId).emit(RealtimeEvent.CallEnded, {
      callId,
      durationSeconds,
      reason,
    });

    logger.info("Call ended", { callId, userId, durationSeconds, reason });
    return updated;
  }

  private async billDirectCall(callerId: string, calleeId: string, callId: string, durationSeconds: number) {
    const callee = await this.prisma.user.findUnique({ where: { id: calleeId }, select: { chatPricePerMinute: true } });
    if (!callee || callee.chatPricePerMinute <= 0) return;

    const minutesBilled = Math.ceil(durationSeconds / 60);
    const nominalCost = minutesBilled * callee.chatPricePerMinute;

    await this.prisma.$transaction(async (tx) => {
      const callerWallet = await tx.wallet.findUnique({ where: { userId: callerId } });
      const chargeAmount = Math.min(nominalCost, callerWallet?.balance ?? 0);
      if (chargeAmount <= 0) return;

      const rawShare = this.config.get<number>("payments.hostBeanSharePercent", 50);
      const sharePercent = Number.isFinite(rawShare) ? Math.min(100, Math.max(0, rawShare)) : 50;
      const hostBeans = Math.floor((chargeAmount * sharePercent) / 100);
      const platformMargin = chargeAmount - hostBeans;

      await this.wallet.deductCoins(callerId, chargeAmount, "CALL_CHARGE", `call:${callId}`, tx);
      if (hostBeans > 0) {
        await this.wallet.addBeans(calleeId, hostBeans, tx);
      }

      logger.info("Direct call billed", {
        callId,
        callerId,
        calleeId,
        chargeAmount,
        hostBeans,
        platformMargin,
        sharePercent,
        nominalCost,
      });
    });
  }

  async rejectCall(callId: string, userId: string) {
    const call = await this.prisma.call.findUnique({
      where: { id: callId },
    });
    if (!call) throw new NotFoundException("Call not found");
    if (call.initiatorId !== userId && call.receiverId !== userId) {
      throw new ForbiddenException("Not a participant in this call");
    }
    const claimed = await this.prisma.call.updateMany({
      where: { id: callId, status: "RINGING" },
      data: { status: "REJECTED", endedAt: new Date() },
    });
    if (claimed.count === 0) throw new BadRequestException("Call not ringing");

    const updated = await this.prisma.call.findUniqueOrThrow({ where: { id: callId } });

    const otherUserId = call.initiatorId === userId ? call.receiverId : call.initiatorId;
    this.gateway.server.to(otherUserId).emit(RealtimeEvent.CallEnded, {
      callId,
      durationSeconds: 0,
      reason: "rejected",
    });

    return updated;
  }

  async failCall(callId: string, reason?: string, requesterId?: string) {
    const call = await this.prisma.call.findUnique({
      where: { id: callId },
    });
    if (!call) return;
    if (requesterId && call.initiatorId !== requesterId && call.receiverId !== requesterId) {
      throw new ForbiddenException("Not a participant in this call");
    }

    const claimed = await this.prisma.call.updateMany({
      where: { id: callId, status: { in: ["INITIATED", "RINGING", "ACTIVE"] } },
      data: { status: "FAILED", endedAt: new Date(), endReason: reason ?? "failed" },
    });
    if (claimed.count === 0) return;

    this.gateway.server.to(call.initiatorId).to(call.receiverId).emit(RealtimeEvent.CallFailed, { callId, reason });
  }

  async listHistory(userId: string) {
    const calls = await this.prisma.call.findMany({
      where: {
        OR: [{ initiatorId: userId }, { receiverId: userId }],
      },
      orderBy: { startedAt: "desc" },
      take: 50,
      select: {
        id: true,
        type: true,
        status: true,
        initiatorId: true,
        receiverId: true,
        startedAt: true,
        endedAt: true,
        durationSeconds: true,
        endReason: true,
        participants: {
          select: {
            userId: true,
            user: {
              select: { id: true, username: true, avatarUrl: true },
            },
          },
        },
      },
    });

    return { items: calls, total: calls.length };
  }

  async getCall(callId: string, requesterId?: string) {
    const call = await this.prisma.call.findUnique({
      where: { id: callId },
      include: {
        initiator: { select: { id: true, username: true, avatarUrl: true } },
        receiver: { select: { id: true, username: true, avatarUrl: true } },
      },
    });
    if (!call) throw new NotFoundException("Call not found");
    if (requesterId && call.initiatorId !== requesterId && call.receiverId !== requesterId) {
      throw new ForbiddenException("Not a participant in this call");
    }
    return call;
  }
}
