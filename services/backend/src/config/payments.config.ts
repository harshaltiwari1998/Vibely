import { registerAs } from "@nestjs/config";

/**
 * Separate namespace from `app` because payment.provider.ts implementations
 * (e.g. RazorpayProvider) read from `payments.*`, not `app.payment.*`.
 */
export default registerAs("payments", () => ({
  provider: process.env.PAYMENT_PROVIDER || "razorpay",
  /**
   * Percentage of charged call coins credited to the host as withdrawable beans.
   * Defaults to 50% so the platform keeps margin for store fees (15–30%),
   * payment gateway fees (2–3%), hosting, and profit.
   */
  hostBeanSharePercent: (() => {
    const raw = Number(process.env.HOST_BEAN_SHARE_PERCENT ?? "50");
    return Number.isFinite(raw) ? Math.min(100, Math.max(0, raw)) : 50;
  })(),
  razorpay: {
    keyId: process.env.RAZORPAY_KEY_ID || "",
    keySecret: process.env.RAZORPAY_KEY_SECRET || "",
    webhookSecret: process.env.RAZORPAY_WEBHOOK_SECRET || "",
    sandbox: (process.env.RAZORPAY_SANDBOX ?? "true") === "true",
  },
  stripe: {
    secretKey: process.env.STRIPE_SECRET_KEY || "",
    publishableKey: process.env.STRIPE_PUBLISHABLE_KEY || "",
    webhookSecret: process.env.STRIPE_WEBHOOK_SECRET || "",
    successUrl: process.env.STRIPE_SUCCESS_URL || "",
    cancelUrl: process.env.STRIPE_CANCEL_URL || "",
  },
  googlePlay: {
    packageName: process.env.GOOGLE_PLAY_PACKAGE_NAME || "com.vibelyChat.app",
    /** Service account key JSON (raw or base64) with access to the Play Developer API. */
    serviceAccountJson: process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON || "",
    /** Tax included in coin package prices, used to split the amount reported to Google. */
    taxPercent: Number(process.env.GOOGLE_PLAY_TAX_PERCENT ?? "18"),
    /** Shared secret token verified on the Pub/Sub RTDN push webhook. */
    rtdnToken: process.env.GOOGLE_PLAY_RTDN_TOKEN || "",
    /** Default ISO region code if a user has no 2-letter country code set. */
    defaultRegionCode: process.env.GOOGLE_PLAY_DEFAULT_REGION || "IN",
  },
}));
