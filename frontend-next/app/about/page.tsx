import { publicMetadata } from '@/lib/metadata';
import { PublicInfoPage } from '@/components/PublicInfoPage';
export default function AboutPage() { return <PublicInfoPage eyebrow="About" title="A thoughtful attendance workflow." intro="ClassSight is an early product experience focused on transparent, reviewable classroom attendance."><section className="section-card"><h2>Product principle</h2><p>Automation should make the next faculty decision clearer, not remove accountability.</p></section></PublicInfoPage>; }

export const metadata = publicMetadata({ title: 'About ClassSight', description: 'Learn how ClassSight builds faculty-in-the-loop classroom attendance software.', path: '/about' });
