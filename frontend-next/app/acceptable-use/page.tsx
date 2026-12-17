import { publicMetadata } from '@/lib/metadata';
import { StaticPage } from '@/components/StaticPage';
export default function AcceptableUsePage() { return <StaticPage title="Acceptable use" eyebrow="Draft, needs lawyer review"><p>Acceptable-use terms require legal review before publication. Draft, needs lawyer review.</p></StaticPage>; }

export const metadata = publicMetadata({ title: 'Acceptable use', description: 'Acceptable use policy for ClassSight classroom attendance services.', path: '/acceptable-use' });
