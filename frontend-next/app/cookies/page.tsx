import { publicMetadata } from '@/lib/metadata';
import { StaticPage } from '@/components/StaticPage';
export default function CookiesPage() { return <StaticPage title="Cookies" eyebrow="Draft, needs lawyer review"><p>ClassSight uses only the storage needed for local preferences and the product session. Draft, needs lawyer review.</p></StaticPage>; }

export const metadata = publicMetadata({ title: 'Cookie notice', description: 'How ClassSight uses essential session and preference cookies.', path: '/cookies' });
