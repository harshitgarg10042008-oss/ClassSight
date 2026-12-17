import { publicMetadata } from '@/lib/metadata';
import { StaticPage } from '@/components/StaticPage';
export default function DpaPage() { return <StaticPage title="Data processing addendum" eyebrow="Draft, needs lawyer review"><p>This draft describes questions to resolve before any institution agreement. Draft, needs lawyer review.</p></StaticPage>; }

export const metadata = publicMetadata({ title: 'Data processing agreement', description: 'Draft ClassSight Data Processing Agreement for institutional deployments.', path: '/dpa' });
