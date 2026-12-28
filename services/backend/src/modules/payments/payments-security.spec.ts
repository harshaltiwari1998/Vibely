import { createHmac } from "crypto";
import { BadRequestException, ForbiddenException } from "@nestjs/common";
import { ConfigService } from "@nestjs/config";
import { WalletService } from "../wallet/wallet.service";
import { StripeProvider } from "./stripe.provider";
import { RazorpayProvider } from "./razorpay.provider";
import { CallsService } from "../calls/calls.service";
import { WithdrawalsService } from "../withdrawals/withdrawals.service";
import { TasksService } from "../tasks/tasks.service";

function mockConfig(values: Record<string, string>) {
  return {
    get: jest.fn((key: string, fallback?: unknown) => values[key] ?? fallback),
  } as unknown as ConfigService;
}

describe("Monetization & security hardening", () => {
  describe("WalletService", () => {
    it("rejects non-positive and non-integer coin amounts", async () => {
      const wallet = new WalletService({} as any, { server: { to: () => ({ emit: jest.fn() }) } } as any);
      await expect(wallet.addCoins("u1", 0)).rejects.toThrow(BadRequestException);
      await expect(wallet.addCoins("u1", -50)).rejects.toThrow(BadRequestException);
      await expect(wallet.addCoins("u1", 10.5)).rejects.toThrow(BadRequestException);
      await expect(wallet.deductCoins("u1", -1)).rejects.toThrow(BadRequestException);
      await expect(wallet.deductBeans("u1", 0)).rejects.toThrow(BadRequestException);
    });

    it("prevents double-spend via atomic balance gte check", async () => {
      const tx = {
        wallet: {
          findUnique: jest.fn().mockResolvedValue({ userId: "u1", balance: 100 }),
          updateMany: jest.fn().mockResolvedValue({ count: 0 }),
        },
      };
      const prisma = { $transaction: (fn: any) => fn(tx) };
      const wallet = new WalletService(prisma as any, {} as any);
      await expect(wallet.deductCoins("u1", 100)).rejects.toThrow("Insufficient balance");
      expect(tx.wallet.updateMany).toHaveBeenCalledWith({
        where: { userId: "u1", balance: { gte: 100 } },
        data: { balance: { decrement: 100 } },
      });
    });

    it("prevents sending a gift to yourself", async () => {
      const wallet = new WalletService({} as any, {} as any);
      await expect(wallet.sendGiftCoins("u1", "u1", 50)).rejects.toThrow("Cannot send gift to yourself");
    });
  });

  describe("StripeProvider webhook verification", () => {
    const secret = "whsec_test_1234567890";
    const provider = new StripeProvider(mockConfig({ "payments.stripe.webhookSecret": secret }));
    const payload = JSON.stringify({ id: "evt_1", type: "checkout.session.completed" });

    it("accepts a valid recent signature", () => {
      const ts = Math.floor(Date.now() / 1000);
      const sig = createHmac("sha256", secret).update(`${ts}.${payload}`).digest("hex");
      expect(provider.verifyWebhookSignature(payload, `t=${ts},v1=${sig}`)).toBe(true);
    });

    it("rejects tampered payloads and stale timestamps", () => {
      const ts = Math.floor(Date.now() / 1000);
      const sig = createHmac("sha256", secret).update(`${ts}.${payload}`).digest("hex");
      expect(provider.verifyWebhookSignature(payload + " ", `t=${ts},v1=${sig}`)).toBe(false);

      const oldTs = ts - 1000;
      const oldSig = createHmac("sha256", secret).update(`${oldTs}.${payload}`).digest("hex");
      expect(provider.verifyWebhookSignature(payload, `t=${oldTs},v1=${oldSig}`)).toBe(false);
    });
  });

  describe("RazorpayProvider", () => {
    it("maps refunded Razorpay status to REFUNDED instead of SUCCEEDED", async () => {
      const provider = new RazorpayProvider(
        mockConfig({
          "payments.razorpay.keyId": "rzp_test_key",
          "payments.razorpay.keySecret": "secret",
        }),
      );
      (provider as any).client = {
        payments: {
          fetch: jest.fn().mockResolvedValue({ id: "pay_1", status: "refunded", amount: 9900, currency: "INR" }),
        },
      };
      const status = await provider.getPaymentStatus("pay_1");
      expect(status.status).toBe("REFUNDED");
    });

    it("rejects verification when fetched payment belongs to a different order", async () => {
      const provider = new RazorpayProvider(
        mockConfig({
          "payments.razorpay.keyId": "rzp_test_key",
          "payments.razorpay.keySecret": "secret",
        }),
      );
      const crypto = require("crypto");
      const validSig = crypto.createHmac("sha256", "secret").update("order_expected|pay_1").digest("hex");
      (provider as any).client = {
        payments: {
          fetch: jest.fn().mockResolvedValue({
            id: "pay_1",
            order_id: "order_other",
            status: "captured",
            amount: 9900,
            currency: "INR",
          }),
        },
      };
      const result = await provider.verifyPayment({
        paymentId: "internal_1",
        providerRef: "order_expected",
        providerPaymentId: "pay_1",
        signature: validSig,
      });
      expect(result.status).toBe("FAILED");
    });
  });

  describe("CallsService", () => {
    it("rejects non-participants from ending a call", async () => {
      const prisma = {
        call: { findUnique: jest.fn().mockResolvedValue({ id: "c1", initiatorId: "u1", receiverId: "u2", status: "ACTIVE", startedAt: new Date() }) },
      };
      const calls = new CallsService(prisma as any, {} as any, {} as any, {} as any, {} as any, mockConfig({}));
      await expect(calls.endCall("c1", "attacker")).rejects.toThrow(ForbiddenException);
    });

    it("does not re-bill or award XP on replayed endCall", async () => {
      const awardXp = jest.fn();
      const deductCoins = jest.fn();
      const emit = jest.fn();
      const prisma = {
        call: {
          findUnique: jest.fn().mockResolvedValue({
            id: "c1",
            initiatorId: "u1",
            receiverId: "u2",
            status: "ENDED",
            startedAt: new Date(Date.now() - 120_000),
          }),
          updateMany: jest.fn().mockResolvedValue({ count: 0 }),
          findUniqueOrThrow: jest.fn().mockResolvedValue({ id: "c1", status: "ENDED" }),
        },
      };
      const calls = new CallsService(
        prisma as any,
        {} as any,
        { awardXp } as any,
        { deductCoins } as any,
        { server: { to: () => ({ emit }) } } as any,
        mockConfig({}),
      );
      await calls.endCall("c1", "u1");
      expect(awardXp).not.toHaveBeenCalled();
      expect(deductCoins).not.toHaveBeenCalled();
      expect(emit).not.toHaveBeenCalled();
    });

    it("applies HOST_BEAN_SHARE_PERCENT commission split when billing a direct call", async () => {
      const deductCoins = jest.fn();
      const addBeans = jest.fn();
      const tx = {
        wallet: { findUnique: jest.fn().mockResolvedValue({ userId: "caller", balance: 500 }) },
      };
      const prisma = {
        call: {
          findUnique: jest.fn().mockResolvedValue({
            id: "c2",
            initiatorId: "caller",
            receiverId: "host",
            matchId: null,
            status: "ACTIVE",
            startedAt: new Date(Date.now() - 60_000),
          }),
          updateMany: jest.fn().mockResolvedValue({ count: 1 }),
          findUniqueOrThrow: jest.fn().mockResolvedValue({ id: "c2", status: "ENDED" }),
        },
        callParticipant: { updateMany: jest.fn() },
        user: { findUnique: jest.fn().mockResolvedValue({ chatPricePerMinute: 100 }) },
        $transaction: (fn: any) => fn(tx),
      };
      const emit = jest.fn();
      const target = { to: () => target, emit };
      const calls = new CallsService(
        prisma as any,
        {} as any,
        { awardXp: jest.fn() } as any,
        { deductCoins, addBeans } as any,
        { server: { to: () => target } } as any,
        mockConfig({ "payments.hostBeanSharePercent": 50 as any }),
      );
      await calls.endCall("c2", "caller");
      expect(deductCoins).toHaveBeenCalledWith("caller", expect.any(Number), "CALL_CHARGE", "call:c2", tx);
      const charged = deductCoins.mock.calls[0][1];
      expect(addBeans).toHaveBeenCalledWith("host", Math.floor(charged * 0.5), tx);
      expect(emit).toHaveBeenCalledTimes(1);
    });
  });

  describe("WithdrawalsService", () => {
    it("rejects unknown review actions", async () => {
      const service = new WithdrawalsService({} as any, {} as any);
      await expect(service.review("w1", "admin", "HACK" as any)).rejects.toThrow(BadRequestException);
    });

    it("prevents double-refund when two REJECT calls race", async () => {
      const addBeans = jest.fn();
      const tx = {
        withdrawalRequest: {
          updateMany: jest.fn().mockResolvedValue({ count: 0 }),
        },
      };
      const prisma = {
        withdrawalRequest: {
          findUnique: jest.fn().mockResolvedValue({ id: "w1", userId: "u1", beansAmount: 10000, status: "PENDING" }),
        },
        $transaction: (fn: any) => fn(tx),
      };
      const service = new WithdrawalsService(prisma as any, { addBeans } as any);
      await expect(service.review("w1", "admin", "REJECT")).rejects.toThrow("Only pending requests can be rejected");
      expect(addBeans).not.toHaveBeenCalled();
    });
  });

  describe("TasksService", () => {
    it("blocks duplicate task claims via unique constraint", async () => {
      const addCoins = jest.fn();
      const tx = {
        taskClaim: { create: jest.fn().mockRejectedValue({ code: "P2002" }) },
      };
      const prisma = {
        user: { findUnique: jest.fn().mockResolvedValue({ id: "u1" }) },
        profile: { findUnique: jest.fn().mockResolvedValue({ bio: "hi" }) },
        giftTransaction: { count: jest.fn().mockResolvedValue(0) },
        coinTransaction: { count: jest.fn().mockResolvedValue(0) },
        liveRoom: { count: jest.fn().mockResolvedValue(0) },
        taskClaim: { findMany: jest.fn().mockResolvedValue([]) },
        $transaction: (fn: any) => fn(tx),
      };
      const tasks = new TasksService(prisma as any, { addCoins } as any, { awardXp: jest.fn() } as any);
      await expect(tasks.claim("u1", "DAILY_CHECKIN")).rejects.toThrow("Task already claimed");
      expect(addCoins).not.toHaveBeenCalled();
    });
  });
});
