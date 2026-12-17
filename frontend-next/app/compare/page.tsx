import { publicMetadata } from '@/lib/metadata';
import type { Metadata } from 'next';
import { PublicInfoPage } from '@/components/PublicInfoPage';

export const metadata = publicMetadata({ title: 'Compare', description: 'How ClassSight compares with manual roll call, RFID cards and fingerprint machines — including where ClassSight is weaker.', path: '/compare' });

const rows: [string, string, string, string, string][] = [
  ['Time per lecture', 'Teacher marks a register by hand (~minutes of lecture time)', 'Tap or swipe each student at a reader', 'Each student presses a finger on a reader', 'One photo plus a short teacher review'],
  ['Hardware needed', 'Paper register', 'Cards per student plus readers at the door', 'Fingerprint scanners at the door', 'Any webcam, phone camera or IP camera'],
  ['Works for large halls', 'Slow and error-prone', 'Queues form at a single reader', 'Queues form at a single reader', 'Designed for wide-angle classroom shots; review still needed'],
  ['Consent model', 'No consent needed', 'Card issue is an institutional record', 'Biometric consent required in most jurisdictions', 'Written consent per student before enrolment; embeddings encrypted at rest'],
  ['Failure mode', 'Illegible handwriting, proxy marking', 'Forgotten or shared card', 'Dirty or worn finger, helper finger', 'Uncertain matches are sent to teacher review, never auto-finalised'],
  ['Offline behaviour', 'Always works', 'Readers need power/network', 'Readers need power/network', 'Capture works on LAN; recognition needs the ClassSight service running'],
  ['Audit trail', 'Paper only', 'Reader logs', 'Reader logs', 'Append-only audit log with actor, old and new values'],
];

export default function ComparePage() {
  return (
    <PublicInfoPage
      eyebrow="Compare"
      title="ClassSight vs the alternatives — honestly."
      intro="No invented figures and no competitor names. This table compares approaches, not vendors. ClassSight is weaker in places; we say so."
    >
      <section className="section-card">
        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>Aspect</th>
                <th>Manual roll call</th>
                <th>RFID cards</th>
                <th>Fingerprint machines</th>
                <th>ClassSight</th>
              </tr>
            </thead>
            <tbody>
              {rows.map(([aspect, manual, rfid, fp, cs]) => (
                <tr key={aspect}>
                  <td><strong>{aspect}</strong></td>
                  <td>{manual}</td>
                  <td>{rfid}</td>
                  <td>{fp}</td>
                  <td>{cs}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      <section className="section-card">
        <h2>Where ClassSight is weaker</h2>
        <ul className="honesty-list">
          <li>It is not instant: a teacher must review uncertain matches before finalising.</li>
          <li>It needs a camera view of the classroom; a blocked or dark camera cannot capture.</li>
          <li>It is new software. We do not claim classroom accuracy figures we have not measured.</li>
          <li>It requires per-student consent and enrolment before it can recognise anyone.</li>
        </ul>
      </section>
    </PublicInfoPage>
  );
}
