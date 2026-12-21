import { createHmac, timingSafeEqual } from "crypto";
import { Injectable, Logger } from "@nestjs/common";
import { ConfigService } from "@nestjs/config";
import {
  CreatePaymentRequest,
  CreatePaymentResponse,
  PaymentProvider,
  PaymentStatusResponse,
  RefundPaymentRequest,
  RefundPaymentResponse,
  VerifyPaymentRequest,
  VerifyPaymentResponse,
} from "./payment.provider";

const STRIPE_API = "https://api.stripe.com/v1";
const DEFAULT_TOLERANCE_SECONDS = 300;

/** Currencies where Stripe expects whole-unit amounts (no * 100 multiplier). */
const ZERO_DECIMAL_CURRENCIES = new Set([
  "BIF", "CLP", "DJF", "GNF", "JPY", "KMF", "KRW", "MGA",
  "PYG", "RWF", "UGX", "VND", "VUV", "XAF", "XOF", "XPF",
]);

function toStripeAmount(amount: number, currency: string): number {
  return ZERO_DECIMAL_CURRENCIES.has(currency.toUpperCase())
    ? Math.round(amount)
    : Math.round(amount * 100);
}

function fromStripeAmount(amount: number, currency: string): number {
  return ZERO_DECIMAL_CURRENCIES.has(currency.toUpperCase()) ? amount : amount / 100;
}

/**
 * Global payment provider backed by Stripe Checkout Sessions REST API.
 * Uses native fetch + crypto so no heavy SDK dependency is required.
 */
@Injectable()
export class StripeProvider implements PaymentProvider {
  private readonly logger = new Logger(StripeProvider.name);
  private readonly secretKey: string;
  private readonly publishableKey: string;
  private readonly webhookSecret: string;
  private readonly successUrl: string;
  private readonly cancelUrl: string;

  constructor(private readonly configService: ConfigService) {
    this.secretKey = this.configService.get<string>("payments.stripe.secretKey", "");
    this.publishableKey = this.configService.get<string>("payments.stripe.publishableKey", "");
    this.webhookSecret = this.configService.get<string>("payments.stripe.webhookSecret", "");
    const webUrl = this.configService.get<string>("app.webUrl", "http://localhost:5173").replace(/\/$/, "");
    this.successUrl = this.configService.get<string>("payments.stripe.successUrl", `${webUrl}/wallet?payment=success`);
    this.cancelUrl = this.configService.get<string>("payments.stripe.cancelUrl", `${webUrl}/wallet?payment=cancelled`);
  }

  get configured(): boolean {
    return Boolean(this.secretKey);
  }

  getProviderName(): string {
    return "stripe";
  }

  private async request<T>(method: "GET" | "POST", path: string, params?: Record<string, string>, idempotencyKey?: string): Promise<T> {
    if (!this.secretKey) {
      throw new Error("Stripe credentials not configured (STRIPE_SECRET_KEY)");
    }
    const headers: Record<string, string> = {
      Authorization: `Bearer ${this.secretKey}`,
    };
    let body: string | undefined;
    if (params) {
      headers["Content-Type"] = "application/x-www-form-urlencoded";
      body = new URLSearchParams(params).toString();
    }
    if (idempotencyKey) {
      headers["Idempotency-Key"] = idempotencyKey;
    }

    const res = await fetch(`${STRIPE_API}${path}`, { method, headers, body });
    const text = await res.text();
    if (!res.ok) {
      this.logger.warn(`Stripe API ${method} ${path} failed: ${res.status}`);
      throw new Error(`Stripe API error ${res.status}: ${text.slice(0, 300)}`);
    }
    return JSON.parse(text) as T;
  }

  async createPayment(request: CreatePaymentRequest): Promise<CreatePaymentResponse> {
    const currency = request.currency.toLowerCase();
    const unitAmount = toStripeAmount(request.amount, currency);
    const paymentId = String(request.metadata?.paymentId ?? "");
    const successSep = this.successUrl.includes("?") ? "&" : "?";
    const cancelSep = this.cancelUrl.includes("?") ? "&" : "?";

    const session = await this.request<{ id: string; url?: string }>(
      "POST",
      "/checkout/sessions",
      {
        mode: "payment",
        "line_items[0][quantity]": "1",
        "line_items[0][price_data][currency]": currency,
        "line_items[0][price_data][unit_amount]": String(unitAmount),
        "line_items[0][price_data][product_data][name]": `${request.coins ?? 0} Vibely Diamonds`,
        success_url: `${this.successUrl}${successSep}paymentId=${encodeURIComponent(paymentId)}&session_id={CHECKOUT_SESSION_ID}`,
        cancel_url: `${this.cancelUrl}${cancelSep}paymentId=${encodeURIComponent(paymentId)}`,
        client_reference_id: paymentId,
        "metadata[paymentId]": paymentId,
        "metadata[userId]": request.userId,
        "metadata[packageId]": request.packageId ?? "",
        "metadata[coins]": String(request.coins ?? 0),
      },
      request.idempotencyKey,
    );

    return {
      paymentId: session.id,
      providerRef: session.id,
      amount: request.amount,
      currency: request.currency,
      status: "PENDING",
      providerKeyId: this.publishableKey,
      redirectUrl: session.url,
    };
  }

  async verifyPayment(request: VerifyPaymentRequest): Promise<VerifyPaymentResponse> {
    const session = await this.request<{
      id: string;
      payment_status: string;
      status: string;
      amount_total?: number;
      currency?: string;
      payment_intent?: string;
    }>("GET", `/checkout/sessions/${encodeURIComponent(request.providerRef)}`);

    if (session.id !== request.providerRef) {
      return { paymentId: request.paymentId, status: "FAILED", amount: 0, currency: "USD" };
    }

    const currency = (session.currency ?? "USD").toUpperCase();
    const amount = fromStripeAmount(session.amount_total ?? 0, currency);

    let status: VerifyPaymentResponse["status"] = "PENDING";
    if (session.payment_status === "paid") {
      status = "SUCCEEDED";
    } else if (session.status === "expired") {
      status = "FAILED";
    }

    return {
      paymentId: request.paymentId,
      status,
      amount,
      currency,
      providerPaymentId: session.payment_intent || session.id,
    };
  }

  async refundPayment(request: RefundPaymentRequest): Promise<RefundPaymentResponse> {
    const params: Record<string, string> = { payment_intent: request.paymentId };
    if (request.amount !== undefined) {
      params.amount = String(Math.round(request.amount * 100));
    }
    if (request.reason) {
      params["metadata[reason]"] = request.reason.slice(0, 500);
    }

    const refund = await this.request<{ id: string; payment_intent: string; amount: number; currency: string; status: string }>(
      "POST",
      "/refunds",
      params,
    );

    return {
      refundId: refund.id,
      paymentId: refund.payment_intent,
      amount: fromStripeAmount(refund.amount, refund.currency),
      status: refund.status === "succeeded" ? "SUCCEEDED" : refund.status === "failed" ? "FAILED" : "PROCESSING",
    };
  }

  async getPaymentStatus(paymentId: string): Promise<PaymentStatusResponse> {
    const session = await this.request<{
      id: string;
      payment_status: string;
      status: string;
      amount_total?: number;
      currency?: string;
    }>("GET", `/checkout/sessions/${encodeURIComponent(paymentId)}`);
    const currency = (session.currency ?? "USD").toUpperCase();
    return {
      paymentId: session.id,
      status: session.payment_status === "paid" ? "SUCCEEDED" : session.status === "expired" ? "FAILED" : "PENDING",
      amount: fromStripeAmount(session.amount_total ?? 0, currency),
      currency,
    };
  }

  /**
   * Verifies Stripe's `Stripe-Signature` header (`t=timestamp,v1=hmac`) against
   * the exact raw request body using constant-time comparison and replay tolerance.
   */
  verifyWebhookSignature(payload: unknown, signature: string): boolean {
    if (!this.webhookSecret || !signature) return false;
    try {
      const parts = signature.split(",").reduce<Record<string, string[]>>((acc, item) => {
        const [k, v] = item.split("=", 2);
        if (k && v) {
          acc[k.trim()] = acc[k.trim()] ?? [];
          acc[k.trim()].push(v.trim());
        }
        return acc;
      }, {});
      const timestamp = parts.t?.[0];
      const candidates = parts.v1 ?? [];
      if (!timestamp || candidates.length === 0) return false;

      const ts = Number(timestamp);
      if (!Number.isFinite(ts) || Math.abs(Date.now() / 1000 - ts) > DEFAULT_TOLERANCE_SECONDS) {
        return false;
      }

      const rawString = Buffer.isBuffer(payload) ? payload.toString("utf8") : String(payload);
      const signedPayload = `${timestamp}.${rawString}`;
      const expected = createHmac("sha256", this.webhookSecret).update(signedPayload, "utf8").digest("hex");
      const expectedBuf = Buffer.from(expected, "hex");

      return candidates.some((sig) => {
        const sigBuf = Buffer.from(sig, "hex");
        return sigBuf.length === expectedBuf.length && timingSafeEqual(sigBuf, expectedBuf);
      });
    } catch {
      return false;
    }
  }
}
