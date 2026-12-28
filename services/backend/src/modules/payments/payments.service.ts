import {
  Injectable,
  BadRequestException,
  ConflictException,
  ForbiddenException,
  NotFoundException,
  Logger,
  OnModuleDestroy,
  OnModuleInit,
  ServiceUnavailableException,
} from "@nestjs/common";
import { randomUUID } from "crypto";
import { PrismaService } from "../../database/prisma.service";
import { PaymentProvider } from "./payment.provider";
import { RazorpayProvider } from "./razorpay.provider";
import { StripeProvider } from "./stripe.provider";
import { WalletService } from "../wallet/wallet.service";
import { ConfigService } from "@nestjs/config";
import { RealtimeGateway } from "../../realtime/realtime.gateway";
import { RealtimeEvent } from "@vibely/types";
import { Prisma } from "@prisma/client";
import { AutoModerationService } from "../auto-moderation/auto-moderation.service";
import { ReferralsService } from "../referrals/referrals.service";
import { GooglePlayApiError, GooglePlayClient } from "./google-play.client";

const logger = new Logger("PaymentsService");

const DEFAULT_PACKAGES = [
  { name: "18,480 Diamonds", coins: 18480, price: 270, currency: "INR" },
  { name: "38,640 Diamonds", coins: 38640, price: 540, currency: "INR" },
  { name: "70,000 Diamonds", coins: 70000, price: 900, currency: "INR" },
  { name: "193,200 Diamonds", coins: 193200, price: 2700, currency: "INR" },
  { name: "386,400 Diamonds", coins: 386400, price: 5400, currency: "INR" },
  { name: "616,000 Diamonds", coins: 616000, price: 9000, currency: "INR" },
];

/** How often to retry unreported user choice billing purchases (Google requires reporting within 24h) and check for voided Play purchases. */
const PLAY_SYNC_INTERVAL_MS = 15 * 60 * 1000;

@Injectable()
export class PaymentsService implements OnModuleInit, OnModuleDestroy {
  private readonly provider: PaymentProvider;
  private readonly razorpay: RazorpayProvider;
  private readonly stripe: StripeProvider;
  private readonly googlePlay: GooglePlayClient;
  private reportTimer?: NodeJS.Timeout;

  constructor(
    private readonly prisma: PrismaService,
    private readonly wallet: WalletService,
    private readonly configService: ConfigService,
    private readonly gateway: RealtimeGateway,
    private readonly autoModeration: AutoModerationService,
    private readonly referrals: ReferralsService,
  ) {
    this.razorpay = new RazorpayProvider(this.configService);
    this.stripe = new StripeProvider(this.configService);
    const providerName = this.configService.get<string>("payments.provider", "razorpay");
    if (providerName === "razorpay") {
      this.provider = this.razorpay;
    } else if (providerName === "stripe") {
      this.provider = this.stripe;
    } else {
      throw new BadRequestException(`Unsupported payment provider: ${providerName}`);
    }
    this.googlePlay = new GooglePlayClient(this.configService);
  }

  private getProviderByName(name: string): PaymentProvider {
    if (name === "stripe") return this.stripe;
    if (name === "razorpay") return this.razorpay;
    return this.provider;
  }

  onModuleInit() {
    if (!this.googlePlay.configured) return;
    this.reportTimer = setInterval(() => {
      this.reportPendingExternalTransactions().catch((e) => logger.error(`External transaction retry failed: ${e}`));
      this.processVoidedGooglePlayPurchases().catch((e) => logger.error(`Voided purchase check failed: ${e}`));
    }, PLAY_SYNC_INTERVAL_MS);
    this.reportTimer.unref();
  }

  onModuleDestroy() {
    if (this.reportTimer) clearInterval(this.reportTimer);
  }

  async getPackages() {
    let packages = await this.prisma.coinPackage.findMany({
      where: { active: true },
      orderBy: { sortOrder: "asc" },
    });

    if (packages.length === 0) {
      packages = await this.seedDefaultPackages();
    }

    return packages.map((p) => ({
      id: p.id,
      name: p.name,
      coins: p.coins,
      price: p.price,
      currency: p.currency,
      playProductId: p.playProductId,
    }));
  }

  async createPayment(
    userId: string,
    dto: { packageId?: string; playProductId?: string; idempotencyKey?: string; externalTransactionToken?: string; provider?: string },
  ) {
    const { packageId, playProductId, idempotencyKey, externalTransactionToken } = dto;

    // Price and coin count always come from the server-side package; never
    // trust amounts sent by the client.
    if (!packageId && !playProductId) {
      throw new BadRequestException("packageId is required");
    }
    const packageRecord = await this.prisma.coinPackage.findFirst({
      where: packageId ? { id: packageId } : { playProductId },
    });
    if (!packageRecord || !packageRecord.active) {
      throw new NotFoundException("Coin package not found");
    }

    const activeProvider =
      dto.provider === "stripe" && this.stripe.configured
        ? this.stripe
        : dto.provider === "razorpay"
          ? this.razorpay
          : this.provider;

    const coinAmount = packageRecord.coins;
    const price = packageRecord.price;
    const paymentCurrency = packageRecord.currency;

    if (idempotencyKey) {
      const existingPayment = await this.prisma.payment.findFirst({
        where: { idempotencyKey, userId, status: { in: ["PENDING", "SUCCEEDED"] } },
      });
      if (existingPayment) {
        if (existingPayment.packageId && existingPayment.packageId !== packageRecord.id) {
          throw new ConflictException("Idempotency key already used for a different package");
        }
        return {
          paymentId: existingPayment.id,
          provider: existingPayment.provider,
          providerRef: existingPayment.providerRef || "",
          amount: existingPayment.amount,
          currency: existingPayment.currency,
          status: existingPayment.status,
          providerKeyId:
            existingPayment.provider === "stripe"
              ? this.configService.get<string>("payments.stripe.publishableKey", "")
              : this.configService.get<string>("payments.razorpay.keyId", ""),
        };
      }
    }

    const key = idempotencyKey || `pay_${randomUUID()}`;
    const payment = await this.prisma.payment.create({
      data: {
        userId,
        provider: activeProvider.getProviderName(),
        packageId: packageRecord.id,
        coins: coinAmount,
        amount: price,
        currency: paymentCurrency,
        status: "PENDING",
        idempotencyKey: key,
        externalTransactionToken: externalTransactionToken || null,
      },
    });

    let providerResponse;
    try {
      providerResponse = await activeProvider.createPayment({
        userId,
        amount: price,
        currency: paymentCurrency,
        packageId: packageRecord.id,
        coins: coinAmount,
        idempotencyKey: key,
        metadata: { paymentId: payment.id },
      });
    } catch (e) {
      await this.prisma.payment.update({ where: { id: payment.id }, data: { status: "FAILED" } }).catch(() => {});
      throw e;
    }

    const updatedPayment = await this.prisma.payment.update({
      where: { id: payment.id },
      data: {
        providerRef: providerResponse.providerRef,
      },
    });

    logger.log("Payment created", { paymentId: updatedPayment.id, userId, provider: updatedPayment.provider, amount: price });
    this.gateway.server.to(userId).emit(RealtimeEvent.PaymentCreated, {
      paymentId: updatedPayment.id,
      amount: updatedPayment.amount,
      currency: updatedPayment.currency,
      coins: updatedPayment.coins,
    });
    return {
      paymentId: updatedPayment.id,
      provider: updatedPayment.provider,
      providerRef: updatedPayment.providerRef || "",
      amount: updatedPayment.amount,
      currency: updatedPayment.currency,
      status: updatedPayment.status,
      providerKeyId: providerResponse.providerKeyId,
      redirectUrl: providerResponse.redirectUrl,
      qrCode: providerResponse.qrCode,
      upiLink: providerResponse.upiLink,
    };
  }

  /**
   * Atomically transitions a PENDING/FAILED payment to SUCCEEDED and credits
   * coins inside the SAME database transaction so concurrent verify/webhook
   * calls can never double-credit.
   */
  private async markPaymentSucceededAndCredit(
    paymentId: string,
    providerPaymentId?: string,
    webhookPayload?: string,
  ): Promise<{ credited: boolean; payment: Prisma.PaymentGetPayload<object> | null }> {
    const result = await this.prisma.$transaction(async (tx) => {
      const claim = await tx.payment.updateMany({
        where: { id: paymentId, status: { in: ["PENDING", "FAILED"] } },
        data: {
          status: "SUCCEEDED",
          ...(providerPaymentId ? { providerPaymentId } : {}),
          ...(webhookPayload ? { webhookPayload } : {}),
          verifiedAt: new Date(),
        },
      });
      if (claim.count === 0) {
        return { credited: false, payment: await tx.payment.findUnique({ where: { id: paymentId } }) };
      }
      const updated = await tx.payment.findUniqueOrThrow({ where: { id: paymentId } });
      if (updated.coins > 0) {
        await this.wallet.addCoins(updated.userId, updated.coins, "PURCHASE", `payment:${paymentId}`, tx);
      }
      return { credited: true, payment: updated };
    });
    return result;
  }

  async verifyPayment(userId: string, paymentId: string, providerPaymentId?: string, signature?: string) {
    const payment = await this.prisma.payment.findUnique({
      where: { id: paymentId },
      include: { package: true },
    });
    if (!payment || payment.userId !== userId) {
      throw new NotFoundException("Payment not found");
    }

    if (payment.status === "SUCCEEDED") {
      return payment;
    }

    if (!payment.providerRef) {
      throw new BadRequestException("Payment has no provider reference");
    }

    const activeProvider = this.getProviderByName(payment.provider);
    const verification = await activeProvider.verifyPayment({
      paymentId: payment.id,
      providerRef: payment.providerRef,
      providerPaymentId,
      signature,
    });

    if (verification.status === "SUCCEEDED") {
      const amountMatches = Math.abs(verification.amount - payment.amount) < 0.01;
      const currencyMatches = verification.currency.toUpperCase() === payment.currency.toUpperCase();
      if (!amountMatches || !currencyMatches) {
        logger.error("Payment amount/currency mismatch on verify", {
          paymentId,
          expectedAmount: payment.amount,
          actualAmount: verification.amount,
          expectedCurrency: payment.currency,
          actualCurrency: verification.currency,
        });
        throw new BadRequestException("Payment amount or currency mismatch");
      }

      const { credited } = await this.markPaymentSucceededAndCredit(paymentId, verification.providerPaymentId);
      if (credited) {
        logger.log("Payment verified and coins credited", { paymentId, userId: payment.userId });
        this.gateway.server.to(payment.userId).emit(RealtimeEvent.PaymentSucceeded, {
          paymentId: payment.id,
          amount: payment.amount,
          currency: payment.currency,
          coins: payment.coins,
        });
        await this.autoModeration.checkUserRisk(payment.userId);
        await this.referrals.rewardRechargeCommission(payment.userId, payment.coins, payment.id).catch((e) => logger.warn(`Referral commission failed: ${e}`));
        await this.reportExternalTransaction(paymentId);
      }
    } else if (verification.status === "REFUNDED") {
      await this.prisma.payment.updateMany({
        where: { id: paymentId, status: { in: ["PENDING", "FAILED"] } },
        data: { status: "REFUNDED", providerPaymentId: verification.providerPaymentId },
      });
    } else if (verification.status === "FAILED") {
      await this.prisma.payment.updateMany({
        where: { id: paymentId, status: "PENDING" },
        data: { status: "FAILED" },
      });
      this.gateway.server.to(payment.userId).emit(RealtimeEvent.PaymentFailed, {
        paymentId: payment.id,
        reason: "Payment verification failed",
      });
    }

    return this.prisma.payment.findUnique({ where: { id: paymentId } });
  }

  /**
   * `rawBody` must be the exact bytes Razorpay sent (before JSON parsing) —
   * the HMAC signature check fails on a re-serialized object even if the
   * data is logically identical, because key order/whitespace can differ.
   */
  async handleWebhook(rawBody: Buffer | string, signature: string) {
    if (!this.razorpay.verifyWebhookSignature(rawBody, signature || "")) {
      logger.warn("Invalid Razorpay webhook signature");
      throw new BadRequestException("Invalid webhook signature");
    }

    let event: {
      event: string;
      payload?: {
        payment?: { entity?: { id: string; order_id: string; status: string; amount?: number; currency?: string } };
        refund?: { entity?: { id: string; payment_id: string; amount?: number } };
      };
    };
    try {
      event = JSON.parse(rawBody.toString());
    } catch {
      throw new BadRequestException("Invalid webhook JSON");
    }

    if (event.event === "payment.refunded" || event.event === "refund.processed") {
      const paymentIdRef = event.payload?.refund?.entity?.payment_id ?? event.payload?.payment?.entity?.id;
      if (paymentIdRef) {
        await this.markExternalRefund(paymentIdRef, rawBody.toString());
      }
      return { success: true };
    }

    if (event.event !== "payment.captured" && event.event !== "payment.failed") {
      return { success: true };
    }

    const entity = event.payload?.payment?.entity;
    if (!entity?.order_id) {
      logger.warn("Webhook missing payment entity", { event: event.event });
      return { success: true };
    }

    const existingPayment = await this.prisma.payment.findFirst({
      where: { providerRef: entity.order_id },
    });
    if (!existingPayment) {
      logger.warn("Webhook received for unknown payment", { orderId: entity.order_id });
      return { success: true };
    }

    if (existingPayment.status === "SUCCEEDED" || existingPayment.status === "REFUNDED") {
      return { success: true };
    }

    if (event.event === "payment.captured" && entity.status === "captured") {
      if (entity.amount !== undefined) {
        const amountOk = Math.abs(entity.amount / 100 - existingPayment.amount) < 0.01;
        const currencyOk = !entity.currency || entity.currency.toUpperCase() === existingPayment.currency.toUpperCase();
        if (!amountOk || !currencyOk) {
          logger.error("Razorpay webhook amount/currency mismatch", { paymentId: existingPayment.id });
          return { success: true };
        }
      }
      const { credited } = await this.markPaymentSucceededAndCredit(existingPayment.id, entity.id, rawBody.toString());
      if (credited) {
        this.gateway.server.to(existingPayment.userId).emit(RealtimeEvent.PaymentSucceeded, {
          paymentId: existingPayment.id,
          amount: existingPayment.amount,
          currency: existingPayment.currency,
          coins: existingPayment.coins,
        });
        await this.autoModeration.checkUserRisk(existingPayment.userId);
        await this.referrals.rewardRechargeCommission(existingPayment.userId, existingPayment.coins, existingPayment.id).catch((e) => logger.warn(`Referral commission failed: ${e}`));
        await this.reportExternalTransaction(existingPayment.id);
      }
      logger.log("Razorpay webhook credited payment", { paymentId: existingPayment.id, credited });
    } else if (event.event === "payment.failed") {
      await this.prisma.payment.updateMany({
        where: { id: existingPayment.id, status: "PENDING" },
        data: { status: "FAILED", providerPaymentId: entity.id, webhookPayload: rawBody.toString() },
      });
    }

    return { success: true };
  }

  /** Public Stripe webhook endpoint (Checkout Session completion, expiry, and charge refunds). */
  async handleStripeWebhook(rawBody: Buffer | string, signature: string) {
    if (!this.stripe.verifyWebhookSignature(rawBody, signature || "")) {
      logger.warn("Invalid Stripe webhook signature");
      throw new BadRequestException("Invalid webhook signature");
    }

    let event: {
      type: string;
      data?: {
        object?: {
          id: string;
          payment_status?: string;
          payment_intent?: string;
          amount_total?: number;
          currency?: string;
          metadata?: { paymentId?: string };
        };
      };
    };
    try {
      event = JSON.parse(rawBody.toString());
    } catch {
      throw new BadRequestException("Invalid webhook JSON");
    }

    const obj = event.data?.object;
    if (!obj) return { received: true };

    if (event.type === "checkout.session.completed" && obj.payment_status === "paid") {
      const payment = await this.prisma.payment.findFirst({
        where: { OR: [{ providerRef: obj.id }, ...(obj.metadata?.paymentId ? [{ id: obj.metadata.paymentId }] : [])] },
      });
      if (!payment) return { received: true };
      if (obj.amount_total !== undefined && obj.currency) {
        const zeroDecimal = ["BIF","CLP","DJF","GNF","JPY","KMF","KRW","MGA","PYG","RWF","UGX","VND","VUV","XAF","XOF","XPF"].includes(obj.currency.toUpperCase());
        const expectedTotal = zeroDecimal ? Math.round(payment.amount) : Math.round(payment.amount * 100);
        if (Math.abs(obj.amount_total - expectedTotal) > 0 || obj.currency.toUpperCase() !== payment.currency.toUpperCase()) {
          logger.error("Stripe webhook amount/currency mismatch", { paymentId: payment.id });
          return { received: true };
        }
      }
      const { credited } = await this.markPaymentSucceededAndCredit(payment.id, obj.payment_intent || obj.id, rawBody.toString());
      if (credited) {
        this.gateway.server.to(payment.userId).emit(RealtimeEvent.PaymentSucceeded, {
          paymentId: payment.id,
          amount: payment.amount,
          currency: payment.currency,
          coins: payment.coins,
        });
        await this.autoModeration.checkUserRisk(payment.userId);
        await this.referrals.rewardRechargeCommission(payment.userId, payment.coins, payment.id).catch((e) => logger.warn(`Referral commission failed: ${e}`));
      }
    } else if (event.type === "checkout.session.expired") {
      await this.prisma.payment.updateMany({
        where: { providerRef: obj.id, status: "PENDING" },
        data: { status: "FAILED", webhookPayload: rawBody.toString() },
      });
    } else if (event.type === "charge.refunded" && obj.payment_intent) {
      await this.markExternalRefund(obj.payment_intent, rawBody.toString());
    }

    return { received: true };
  }

  /** Public Google Play Real-Time Developer Notification (Pub/Sub push) endpoint. */
  async handleGooglePlayRtdn(body: { message?: { data?: string } }, authToken?: string) {
    const expected = this.configService.get<string>("payments.googlePlay.rtdnToken", "");
    if (!expected || authToken !== expected) {
      throw new ForbiddenException("Invalid RTDN verification token");
    }
    const raw = body?.message?.data;
    if (!raw) return { ok: true };

    let notification: { voidedPurchaseNotification?: { purchaseToken?: string } };
    try {
      notification = JSON.parse(Buffer.from(raw, "base64").toString("utf8"));
    } catch {
      return { ok: true };
    }

    if (notification.voidedPurchaseNotification?.purchaseToken) {
      await this.voidGooglePlayToken(notification.voidedPurchaseNotification.purchaseToken);
    }
    return { ok: true };
  }

  private async markExternalRefund(providerPaymentId: string, webhookPayload?: string) {
    const payment = await this.prisma.payment.findFirst({ where: { providerPaymentId } });
    if (!payment || payment.status !== "SUCCEEDED") return;

    await this.prisma.$transaction(async (tx) => {
      const claim = await tx.payment.updateMany({
        where: { id: payment.id, status: "SUCCEEDED" },
        data: { status: "REFUNDED", ...(webhookPayload ? { webhookPayload } : {}) },
      });
      if (claim.count === 0) return;
      const wallet = await tx.wallet.findUnique({ where: { userId: payment.userId } });
      const recoverable = Math.min(payment.coins, wallet?.balance ?? 0);
      if (recoverable > 0) {
        await this.wallet.deductCoins(payment.userId, recoverable, "REFUND", `refund:${payment.id}`, tx);
      }
      logger.warn("External refund processed", {
        paymentId: payment.id,
        coinsRecovered: recoverable,
        coinsShort: payment.coins - recoverable,
      });
    });
    await this.autoModeration.checkUserRisk(payment.userId);
  }

  async getPaymentStatus(userId: string, paymentId: string) {
    const payment = await this.prisma.payment.findUnique({
      where: { id: paymentId },
      include: { package: true },
    });
    if (!payment || payment.userId !== userId) {
      throw new NotFoundException("Payment not found");
    }
    return {
      paymentId: payment.id,
      status: payment.status,
      amount: payment.amount,
      currency: payment.currency,
      coins: payment.coins,
      provider: payment.provider,
      providerRef: payment.providerRef,
      createdAt: payment.createdAt,
      verifiedAt: payment.verifiedAt,
    };
  }

  async listTransactions(userId: string) {
    const payments = await this.prisma.payment.findMany({
      where: { userId },
      orderBy: { createdAt: "desc" },
      take: 100,
    });
    return { items: payments, total: payments.length };
  }

  async refundPayment(paymentId: string, amount?: number, reason?: string) {
    const payment = await this.prisma.payment.findUnique({
      where: { id: paymentId },
    });
    if (!payment) {
      throw new NotFoundException("Payment not found");
    }
    if (payment.status !== "SUCCEEDED") {
      throw new BadRequestException("Payment is not in refundable state");
    }
    if (!payment.providerPaymentId) {
      throw new BadRequestException("Payment has no provider charge id to refund");
    }

    const refundAmount = amount ?? payment.amount;
    if (!Number.isFinite(refundAmount) || refundAmount <= 0 || refundAmount > payment.amount) {
      throw new BadRequestException("Invalid refund amount");
    }

    const activeProvider = this.getProviderByName(payment.provider);
    const refund = await activeProvider.refundPayment({
      paymentId: payment.providerPaymentId,
      amount: refundAmount,
      reason,
    });

    if (refund.status === "PROCESSING" || refund.status === "SUCCEEDED") {
      await this.prisma.$transaction(async (tx) => {
        const claim = await tx.payment.updateMany({
          where: { id: paymentId, status: "SUCCEEDED" },
          data: { status: "REFUNDED" },
        });
        if (claim.count === 0) return;

        const refundCoins = Math.round((payment.coins * refundAmount) / payment.amount);
        const wallet = await tx.wallet.findUnique({ where: { userId: payment.userId } });
        const recoverable = Math.min(refundCoins, wallet?.balance ?? 0);
        if (recoverable > 0) {
          await this.wallet.deductCoins(payment.userId, recoverable, "REFUND", `refund:${paymentId}`, tx);
        }
        logger.warn("Payment refunded", {
          paymentId,
          refundAmount,
          refundId: refund.refundId,
          coinsRecovered: recoverable,
          coinsShort: refundCoins - recoverable,
        });
      });
    }

    return refund;
  }

  private async seedDefaultPackages() {
    const results = [];
    for (let i = 0; i < DEFAULT_PACKAGES.length; i++) {
      const pkg = DEFAULT_PACKAGES[i];
      const playProductId = `coins_${pkg.coins}`;
      results.push(
        await this.prisma.coinPackage.upsert({
          where: { playProductId },
          update: {},
          create: {
            name: pkg.name,
            coins: pkg.coins,
            price: pkg.price,
            currency: pkg.currency,
            playProductId,
            sortOrder: i,
            active: true,
          },
        }),
      );
    }
    return results;
  }

  /**
   * Credits a Google Play Billing purchase made in the Android app. Safe to
   * call repeatedly for the same token (the app re-sends unconsumed purchases
   * on startup); coins are credited at most once.
   */
  async verifyGooglePlayPurchase(userId: string, productId: string, purchaseToken: string) {
    if (!this.googlePlay.configured) {
      throw new ServiceUnavailableException("Google Play purchases are not configured");
    }
    const pkg = await this.prisma.coinPackage.findUnique({ where: { playProductId: productId } });
    if (!pkg) throw new NotFoundException("Unknown product");

    const idempotencyKey = `gplay_${purchaseToken}`;
    let payment = await this.prisma.payment.findUnique({ where: { idempotencyKey } });
    if (payment && payment.userId !== userId) {
      throw new ConflictException("Purchase belongs to another account");
    }

    if (!payment || payment.status !== "SUCCEEDED") {
      let purchase;
      try {
        purchase = await this.googlePlay.getProductPurchase(productId, purchaseToken);
      } catch (e) {
        if (e instanceof GooglePlayApiError && (e.status === 400 || e.status === 404 || e.status === 410)) {
          throw new BadRequestException("Invalid purchase token");
        }
        throw e;
      }
      if (purchase.purchaseState === 2) return { status: "PENDING" as const, coins: 0 };
      if (purchase.purchaseState !== 0) throw new BadRequestException("Purchase was cancelled");
      if (purchase.obfuscatedExternalAccountId && purchase.obfuscatedExternalAccountId !== userId) {
        throw new ForbiddenException("Purchase belongs to another account");
      }
      const quantity = Math.max(1, purchase.quantity ?? 1);

      if (!payment) {
        try {
          payment = await this.prisma.payment.create({
            data: {
              userId,
              provider: "google_play",
              providerRef: purchaseToken,
              providerPaymentId: purchase.orderId ?? null,
              packageId: pkg.id,
              coins: pkg.coins * quantity,
              amount: pkg.price * quantity,
              currency: pkg.currency,
              status: "PENDING",
              idempotencyKey,
            },
          });
        } catch (e) {
          if (e instanceof Prisma.PrismaClientKnownRequestError && e.code === "P2002") {
            return { status: "PENDING" as const, coins: 0 };
          }
          throw e;
        }
      }

      const { credited, payment: updated } = await this.markPaymentSucceededAndCredit(payment.id, purchase.orderId ?? undefined);
      if (updated) payment = updated;
      if (credited) {
        logger.log("Google Play purchase credited", { paymentId: payment.id, userId, productId });
        this.gateway.server.to(userId).emit(RealtimeEvent.PaymentSucceeded, {
          paymentId: payment.id,
          amount: payment.amount,
          currency: payment.currency,
          coins: payment.coins,
        });
        await this.autoModeration.checkUserRisk(userId);
        await this.referrals.rewardRechargeCommission(userId, payment.coins, payment.id).catch((e) => logger.warn(`Referral commission failed: ${e}`));
      }
    }

    // Consume so the same coin pack can be bought again. Failure is not fatal:
    // the app re-sends unconsumed purchases and we retry here.
    try {
      await this.googlePlay.consumeProductPurchase(productId, purchaseToken);
    } catch (e) {
      logger.warn(`Consume failed for payment ${payment.id}: ${(e as Error).message}`);
    }
    return { status: "SUCCEEDED" as const, paymentId: payment.id, coins: payment.coins };
  }

  /**
   * Reports a Razorpay purchase the user chose on Play's user choice billing
   * screen to Google (required within 24 hours). No-op for other payments.
   */
  private async reportExternalTransaction(paymentId: string) {
    const payment = await this.prisma.payment.findUnique({
      where: { id: paymentId },
      include: { user: { select: { country: true } } },
    });
    if (!payment?.externalTransactionToken || payment.googleReportedAt || payment.status !== "SUCCEEDED") return;
    if (!this.googlePlay.configured) {
      logger.error(`Cannot report user choice billing payment ${paymentId}: GOOGLE_PLAY_SERVICE_ACCOUNT_JSON is not set`);
      return;
    }

    const defaultRegion = this.configService.get<string>("payments.googlePlay.defaultRegionCode", "IN");
    const userCountry = payment.user?.country?.trim().toUpperCase();
    const regionCode = userCountry && /^[A-Z]{2}$/.test(userCountry) ? userCountry : defaultRegion;
    const taxPercent = this.configService.get<number>("payments.googlePlay.taxPercent", 18);
    const totalMicros = payment.amount * 1_000_000;
    const preTaxMicros = Math.round((totalMicros * 100) / (100 + taxPercent));
    try {
      await this.googlePlay.reportExternalTransaction({
        externalTransactionId: payment.id,
        externalTransactionToken: payment.externalTransactionToken,
        transactionTime: payment.verifiedAt ?? payment.createdAt,
        currency: payment.currency,
        preTaxMicros: BigInt(preTaxMicros),
        taxMicros: BigInt(totalMicros - preTaxMicros),
        regionCode,
      });
    } catch (e) {
      if (!(e instanceof GooglePlayApiError && e.status === 409)) {
        logger.warn(`External transaction report failed for ${paymentId}; will retry`);
        return;
      }
    }
    await this.prisma.payment.update({ where: { id: paymentId }, data: { googleReportedAt: new Date() } });
    logger.log("External transaction reported to Google Play", { paymentId, regionCode });
  }

  private async voidGooglePlayToken(purchaseToken: string) {
    const payment = await this.prisma.payment.findUnique({ where: { idempotencyKey: `gplay_${purchaseToken}` } });
    if (!payment || payment.status !== "SUCCEEDED") return;

    const voided = await this.prisma.$transaction(async (tx) => {
      const claim = await tx.payment.updateMany({
        where: { id: payment.id, status: "SUCCEEDED" },
        data: { status: "REFUNDED" },
      });
      if (claim.count === 0) return false;
      const wallet = await tx.wallet.findUnique({ where: { userId: payment.userId } });
      const recoverable = Math.min(payment.coins, wallet?.balance ?? 0);
      if (recoverable > 0) {
        await this.wallet.deductCoins(payment.userId, recoverable, "REFUND", `refund:${payment.id}`, tx);
      }
      logger.warn("Google Play purchase voided", {
        paymentId: payment.id,
        userId: payment.userId,
        coinsRecovered: recoverable,
        coinsShort: payment.coins - recoverable,
      });
      return true;
    });
    if (voided) {
      await this.autoModeration.checkUserRisk(payment.userId);
    }
  }

  /**
   * Takes back coins for Google Play purchases that were refunded or charged
   * back. Safe across multiple instances because voidGooglePlayToken claims
   * the payment atomically inside a transaction.
   */
  private async processVoidedGooglePlayPurchases() {
    const since = new Date(Date.now() - 30 * 24 * 60 * 60 * 1000);
    const voided = await this.googlePlay.listVoidedPurchases(since);
    for (const v of voided) {
      await this.voidGooglePlayToken(v.purchaseToken);
    }
  }

  private async reportPendingExternalTransactions() {
    const pending = await this.prisma.payment.findMany({
      where: { status: "SUCCEEDED", externalTransactionToken: { not: null }, googleReportedAt: null },
      select: { id: true },
      take: 100,
    });
    for (const p of pending) {
      await this.reportExternalTransaction(p.id);
    }
  }
}
