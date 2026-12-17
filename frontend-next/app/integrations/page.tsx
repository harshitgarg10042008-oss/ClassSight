import { publicMetadata } from '@/lib/metadata';
import { PublicInfoPage } from '@/components/PublicInfoPage';
export default function IntegrationsPage() { return <PublicInfoPage eyebrow="Integrations" title="Connect when your institution is ready." intro="ERP and LMS integrations are coming soon unless an existing endpoint is explicitly marked wired." preview><section className="section-card"><h2>Coming soon</h2><p>Integration adapters will be documented with their data contracts before being enabled.</p></section></PublicInfoPage>; }

export const metadata = publicMetadata({ title: 'Integrations', description: 'Connect ClassSight attendance records with institutional ERP, LMS, and webhooks.', path: '/integrations' });
