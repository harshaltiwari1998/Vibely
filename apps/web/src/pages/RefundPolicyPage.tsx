import { Link } from "react-router-dom";
import { Page } from "../components/Page";
import { APP_NAME } from "../brand";

const SUPPORT_EMAIL = import.meta.env.VITE_SUPPORT_EMAIL as string | undefined;
const LAST_UPDATED = "20 December 2026";

export function RefundPolicyPage() {
  return (
    <Page title="Refund & Cancellation Policy" description={`Last updated: ${LAST_UPDATED}`}>
      <div className="card space-y-4 text-sm leading-6 text-gray-700">
        <p>
          This policy explains how purchases, refunds, and cancellations work for coins/diamonds, VIP
          memberships, and digital items on {APP_NAME}.
        </p>

        <h2 className="text-base font-semibold">1. Digital Goods</h2>
        <p>
          Coins/diamonds, virtual gifts, VIP memberships, and mall items are digital goods delivered
          immediately upon verified payment. Once delivered or consumed, purchases are generally non-refundable
          except where required by applicable law or in the cases below.
        </p>

        <h2 className="text-base font-semibold">2. Eligible Refund Cases</h2>
        <ul className="list-disc space-y-1 pl-5">
          <li>Duplicate charges for the same order.</li>
          <li>Payment was debited but coins were not credited after verification.</li>
          <li>Unauthorized or fraudulent charges confirmed during investigation.</li>
        </ul>

        <h2 className="text-base font-semibold">3. How to Request a Refund</h2>
        <ul className="list-disc space-y-1 pl-5">
          <li>
            <b>Google Play purchases (Android):</b> Request a refund directly through your Google Play Store
            order history in accordance with Google Play's refund policy.
          </li>
          <li>
            <b>Razorpay / Stripe purchases (Web or User Choice Billing):</b> Contact our support team with your
            payment ID, account email, and date of transaction within 7 days of the charge. Approved refunds
            are issued back to the original payment method within 5–10 business days.
          </li>
        </ul>

        <h2 className="text-base font-semibold">4. Chargebacks & Account Deletion</h2>
        <p>
          If a purchase is refunded or charged back, the corresponding coins are deducted from your wallet
          (up to your available balance). Repeated fraudulent chargebacks may result in account restriction
          or permanent suspension. Deleting your account at{" "}
          <Link to="/delete-account" className="underline">/delete-account</Link> forfeits any unused coins.
        </p>

        <h2 className="text-base font-semibold">5. Support Contact</h2>
        <p>
          {SUPPORT_EMAIL ? (
            <>Email: <a className="underline" href={`mailto:${SUPPORT_EMAIL}`}>{SUPPORT_EMAIL}</a></>
          ) : (
            <>Please use the developer support email listed on the {APP_NAME} app store listing.</>
          )}
        </p>
      </div>
    </Page>
  );
}
