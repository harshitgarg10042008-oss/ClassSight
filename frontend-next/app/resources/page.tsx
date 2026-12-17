import { publicMetadata } from '@/lib/metadata';
import { PublicInfoPage } from '@/components/PublicInfoPage';
export default function ResourcesPage() { return <PublicInfoPage eyebrow="Resources" title="Practical notes for rollout." intro="Guidance for capture quality, consent conversations, and review workflows is being assembled."><section className="section-card"><h2>Coming soon</h2><p>Resources will be published with versioned examples and explicit preview labels.</p></section></PublicInfoPage>; }

export const metadata = publicMetadata({ title: 'Resources', description: 'Guides, privacy notices, and evaluation resources for ClassSight.', path: '/resources' });
