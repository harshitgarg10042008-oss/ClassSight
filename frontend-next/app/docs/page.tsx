import { publicMetadata } from '@/lib/metadata';
import { PublicInfoPage } from '@/components/PublicInfoPage';
export default function DocsPage() { return <PublicInfoPage eyebrow="Documentation" title="Build with a clear boundary." intro="Read the repository runbooks and API notes for the wired local experience."><section className="section-card"><h2>Documentation status</h2><p>Operational and API documentation lives in the repository docs folder. Public documentation pages are a preview until published.</p></section></PublicInfoPage>; }

export const metadata = publicMetadata({ title: 'Documentation index', description: 'Guides for faculty, administrators, and institutional pilots on ClassSight.', path: '/docs' });
