import type { Metadata } from 'next';
import { publicMetadata } from '@/lib/metadata';

export const metadata: Metadata = publicMetadata({
  title: 'Contact',
  description: 'Get in touch with the ClassSight team for pilots, pricing, or deployment questions.',
  path: '/contact',
});

export default function Layout({ children }: { children: React.ReactNode }) {
  return children;
}
