import type { Metadata } from 'next';
import { site } from '@/config/site';

const SITE_URL = process.env.NEXT_PUBLIC_SITE_URL || 'https://classsight.internal';

export const DEFAULT_DESCRIPTION =
  'Capture, review, and finalize classroom attendance with a faculty review step.';

export function publicMetadata({
  title,
  description = DEFAULT_DESCRIPTION,
  path = '/',
}: {
  title: string;
  description?: string;
  path?: string;
}): Metadata {
  const fullTitle = title.includes(site.name) ? title : `${title} | ${site.name}`;
  return {
    metadataBase: new URL(SITE_URL),
    title: fullTitle,
    description,
    openGraph: {
      title: fullTitle,
      description,
      url: path,
      siteName: site.name,
      images: [
        {
          url: '/og.png',
          width: 1200,
          height: 630,
          alt: `${site.name} — Attendance that keeps faculty in control`,
        },
      ],
      locale: 'en_US',
      type: 'website',
    },
    twitter: {
      card: 'summary_large_image',
      title: fullTitle,
      description,
      images: ['/og.png'],
    },
  };
}
