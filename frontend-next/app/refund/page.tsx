import { publicMetadata } from '@/lib/metadata';
import { StaticPage } from '@/components/StaticPage';
export default function RefundPage() { return <StaticPage title="Refund policy" eyebrow="Draft, needs lawyer review"><p>Pricing and refund terms are not configured. Draft, needs lawyer review.</p></StaticPage>; }

export const metadata = publicMetadata({ title: 'Refund policy', description: 'Institutional subscription refund policy for ClassSight.', path: '/refund' });
