import { publicMetadata } from '@/lib/metadata';
import Link from 'next/link';

export const metadata = publicMetadata({ title: 'Data deletion', description: 'How to request deletion of student biometric templates and account data in ClassSight.', path: '/data-deletion' });

export default function DataDeletionPage() {
  return (
    <main className="legal-shell">
      <article className="legal-card"><div className="draft-banner">Draft: have a lawyer review before publishing.</div>
        <Link href="/" className="legal-brand">ClassSight</Link>
        <span className="eyebrow">Data deletion</span>
        <h1>Request deletion of your data</h1>
        <p>ClassSight stores attendance records, student identifiers, and encrypted face embeddings only to run classroom attendance for the institution you belong to.</p>
        <h2>Students and parents</h2>
        <p>Biometric enrollment and attendance data belong to your institution. Ask your institution&apos;s administrator to correct, export, or delete your enrollment and attendance records. Guardians of minor students can make the same request through the institution.</p>
        <h2>Teachers and staff</h2>
        <p>Institution administrators can remove accounts and associated data from the admin panel. To delete an entire institution workspace, contact the platform owner through the contact page.</p>
        <h2>What is deleted</h2>
        <p>On request, the institution administrator can delete a student&apos;s face embedding, enrollment record, and attendance history. Deleting an account removes sign-in credentials and session tokens immediately.</p>
        <h2>Retention</h2>
        <p>Data is kept only as long as the institution needs it for attendance records and dispute resolution, per the institution&apos;s retention policy. Backups age out on the normal backup rotation.</p>
        <p className="legal-links"><Link href="/privacy">Privacy notice</Link><Link href="/contact">Contact us</Link><Link href="/app">Back to workspace</Link></p>
      </article>
    </main>
  );
}
