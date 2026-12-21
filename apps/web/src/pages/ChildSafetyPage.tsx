import { Page } from "../components/Page";
import { APP_NAME } from "../brand";

const SUPPORT_EMAIL = import.meta.env.VITE_SUPPORT_EMAIL as string | undefined;
const LAST_UPDATED = "20 December 2026";

export function ChildSafetyPage() {
  return (
    <Page title="Child Safety Standards" description={`Last updated: ${LAST_UPDATED}`}>
      <div className="card space-y-4 text-sm leading-6 text-gray-700">
        <p>
          {APP_NAME} has a <b>zero-tolerance policy</b> toward Child Sexual Abuse and Exploitation (CSAE) and
          Child Sexual Abuse Material (CSAM). Our platform is strictly restricted to adults aged <b>18 years
          and older</b>.
        </p>

        <h2 className="text-base font-semibold">1. Age Gate & Prevention</h2>
        <ul className="list-disc space-y-1 pl-5">
          <li>Every user must provide their date of birth during registration and confirm they are 18+.</li>
          <li>Both client apps and the backend server independently reject any account under 18 years old.</li>
          <li>Accounts suspected of belonging to a minor are immediately suspended and permanently removed upon verification.</li>
        </ul>

        <h2 className="text-base font-semibold">2. In-App Reporting & Blocking</h2>
        <p>
          Users can report and block any account directly inside the app during 1-to-1 video calls, live
          streams, party voice rooms, and text chats using the <b>Report / Safety</b> control, including a
          dedicated <b>Underage / child safety concern</b> report reason.
        </p>

        <h2 className="text-base font-semibold">3. Moderation & Response</h2>
        <ul className="list-disc space-y-1 pl-5">
          <li>Reports involving underage safety or CSAE/CSAM are prioritized for urgent human review within 24 hours.</li>
          <li>Repeated distinct user reports trigger automated account restriction and suspension pending review.</li>
          <li>Confirmed violators are permanently banned, their sessions are immediately revoked, and relevant records are preserved for law enforcement as required by law.</li>
        </ul>

        <h2 className="text-base font-semibold">4. Law Enforcement & Legal Compliance</h2>
        <p>
          We comply with all applicable child safety laws, including reporting confirmed CSAM to the National
          Center for Missing &amp; Exploited Children (NCMEC) and cooperating with relevant national and
          international law enforcement authorities (including authorities under India's POCSO Act and IT Act,
          and equivalent global frameworks).
        </p>

        <h2 className="text-base font-semibold">5. Child Safety Point of Contact</h2>
        <p>
          To report child safety concerns or reach our designated safety officer:
          {SUPPORT_EMAIL ? (
            <> <a className="underline" href={`mailto:${SUPPORT_EMAIL}`}>{SUPPORT_EMAIL}</a></>
          ) : (
            <> please use the developer support email listed on the {APP_NAME} Google Play store listing.</>
          )}
        </p>
      </div>
    </Page>
  );
}
