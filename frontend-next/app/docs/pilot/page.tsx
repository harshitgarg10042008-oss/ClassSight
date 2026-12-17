import { publicMetadata } from '@/lib/metadata';
import Link from 'next/link';
import { PublicInfoPage } from '@/components/PublicInfoPage';

export const metadata = publicMetadata({ title: 'Pilot guide', description: 'Step-by-step pilot setup guide for institutions evaluating ClassSight.', path: '/docs/pilot' });

export default function PilotDocsPage() {
  return (
    <PublicInfoPage
      eyebrow="Documentation"
      title="14-Day Institution Pilot"
      intro="Every new institution starts with a free 14-day pilot before choosing an annual or monthly student band."
    >
      <section className="section-card" style={{ display: 'grid', gap: 12 }}>
        <h2>What is included in the pilot</h2>
        <ul style={{ paddingLeft: 20, margin: 0, display: 'grid', gap: 8 }}>
          <li><strong>Duration:</strong> 14 days from account verification.</li>
          <li><strong>Scope:</strong> 1 active class section and up to 60 enrolled students.</li>
          <li><strong>Concurrency:</strong> At most 3 free pilots run across the platform at a time.</li>
          <li><strong>Discovery month:</strong> After the pilot, your first paid month bills at the standard band for the highest active student count at month end with no surcharge.</li>
        </ul>
        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', marginTop: 8 }}>
          <Link href="/signup" className="cs-button button-primary">Start free pilot</Link>
          <Link href="/pricing" className="cs-button button-outline">View pricing bands</Link>
        </div>
      </section>
    </PublicInfoPage>
  );
}
