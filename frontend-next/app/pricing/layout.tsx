import type { Metadata } from 'next';
import { publicMetadata } from '@/lib/metadata';

export const metadata: Metadata = publicMetadata({
  title: 'Plans & Pricing',
  description:
    'Transparent monthly per-student pricing for Essential, Pro, and Advanced plans with prepaid 3, 6, and 12-month discounts.',
  path: '/pricing',
});

export default function PricingLayout({ children }: { children: React.ReactNode }) {
  return children;
}
