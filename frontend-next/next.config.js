const apiBaseUrl = process.env.NEXT_PUBLIC_API_BASE_URL || '';
let apiOrigin = '';
try {
  if (apiBaseUrl) apiOrigin = new URL(apiBaseUrl).origin;
} catch {
  apiOrigin = '';
}

const securityHeaders = [
  {
    key: 'Content-Security-Policy',
    value: [
      "default-src 'self'",
      "script-src 'self' 'unsafe-inline' https://checkout.razorpay.com",
      "style-src 'self' 'unsafe-inline'",
      "img-src 'self' data: blob:",
      "font-src 'self' data:",
      `connect-src 'self' ${apiOrigin} https://api.razorpay.com https://lumberjack.razorpay.com`.replace(/\s+/g, ' ').trim(),
      "frame-src https://api.razorpay.com https://checkout.razorpay.com",
      "frame-ancestors 'none'",
      "base-uri 'self'",
      "form-action 'self'",
    ].join('; '),
  },
  { key: 'X-Frame-Options', value: 'DENY' },
  { key: 'X-Content-Type-Options', value: 'nosniff' },
  { key: 'Referrer-Policy', value: 'strict-origin-when-cross-origin' },
  { key: 'Permissions-Policy', value: 'camera=(self), microphone=(), geolocation=()' },
  { key: 'Strict-Transport-Security', value: 'max-age=31536000; includeSubDomains' },
];

/** @type {import('next').NextConfig} */
const nextConfig = {
  output: 'standalone',
  poweredByHeader: false,
  async headers() {
    return [{ source: '/:path*', headers: securityHeaders }];
  },
  async redirects() {
    return [
      { source: '/home', destination: '/', permanent: true },
      { source: '/enrollment', destination: '/app/enrollment', permanent: true },
      { source: '/analytics', destination: '/app/analytics', permanent: true },
      { source: '/teacher', destination: '/app/teacher', permanent: true },
      { source: '/student', destination: '/app/student', permanent: true },
      { source: '/hod', destination: '/app/hod', permanent: true },
    ];
  },
};
module.exports = nextConfig;
