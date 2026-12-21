import { Link } from "react-router-dom";
import { Page } from "../components/Page";
import { APP_NAME } from "../brand";

const SUPPORT_EMAIL = import.meta.env.VITE_SUPPORT_EMAIL as string | undefined;
const LAST_UPDATED = "20 December 2026";

export function TermsPage() {
  return (
    <Page title="Terms of Service" description={`Last updated: ${LAST_UPDATED}`}>
      <div className="card space-y-4 text-sm leading-6 text-gray-700">
        <p>
          Welcome to {APP_NAME}. By creating an account or using our mobile app or website, you agree to
          these Terms of Service, our <Link to="/privacy" className="underline">Privacy Policy</Link>, our{" "}
          <Link to="/child-safety" className="underline">Child Safety Standards</Link>, and our{" "}
          <Link to="/refund" className="underline">Refund Policy</Link>.
        </p>

        <h2 className="text-base font-semibold">1. Eligibility (18+ Only)</h2>
        <p>
          You must be at least 18 years old and legally able to enter into a binding agreement to use{" "}
          {APP_NAME}. We immediately terminate any account found to belong to a minor.
        </p>

        <h2 className="text-base font-semibold">2. Zero-Tolerance User Content Rules</h2>
        <p>
          You are solely responsible for your behavior and content during video calls, voice rooms, live
          streams, and chats. You must <b>never</b>:
        </p>
        <ul className="list-disc space-y-1 pl-5">
          <li>Post, stream, or share sexually explicit content, nudity, or non-consensual imagery.</li>
          <li>Engage in any form of child sexual abuse or exploitation (CSAE/CSAM).</li>
          <li>Harass, threaten, bully, impersonate, or use hate speech against other users.</li>
          <li>Conduct scams, fraud, phishing, spam, or promote illegal activities.</li>
          <li>Record or redistribute another user's video/audio call without their consent.</li>
        </ul>
        <p>
          We maintain in-app <b>Report</b> and <b>Block</b> tools across calls, live rooms, party rooms, and
          chats. Our moderation team reviews reported content and takes action—including account restriction,
          suspension, or permanent ban—typically within 24 hours.
        </p>

        <h2 className="text-base font-semibold">3. Virtual Currency, Gifts & VIP</h2>
        <p>
          Coins/diamonds, virtual gifts, VIP memberships, and mall items are digital goods for use solely
          within {APP_NAME}. They have no cash value, are non-transferable between accounts outside the app's
          gifting features, and are forfeited upon account deletion or permanent ban for policy violations.
          Earnings ("beans") may be withdrawn subject to minimum thresholds, fraud checks, applicable taxes,
          and identity verification.
        </p>

        <h2 className="text-base font-semibold">4. Account Termination</h2>
        <p>
          You may delete your account at any time in <i>Settings → Delete account</i> or at{" "}
          <Link to="/delete-account" className="underline">/delete-account</Link>. We may restrict, suspend,
          or terminate accounts that violate these terms, attempt payment fraud, or compromise user safety.
        </p>

        <h2 className="text-base font-semibold">5. Disclaimers & Liability</h2>
        <p>
          {APP_NAME} is provided "as is" without warranties of uninterrupted availability. To the maximum extent
          permitted by applicable law, we are not liable for indirect, incidental, or consequential damages
          arising from user interactions or service interruptions.
        </p>

        <h2 className="text-base font-semibold">6. Changes & Contact</h2>
        <p>
          We may update these terms from time to time. Continued use after changes constitutes acceptance.
          {SUPPORT_EMAIL ? (
            <> Contact: <a className="underline" href={`mailto:${SUPPORT_EMAIL}`}>{SUPPORT_EMAIL}</a></>
          ) : (
            <> Contact us through the support email listed on our app store listing.</>
          )}
        </p>
      </div>
    </Page>
  );
}
