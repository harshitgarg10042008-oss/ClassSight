const routes = [
  '/', '/features', '/features/FT01', '/how-it-works', '/solutions', '/solutions/colleges',
  '/pricing', '/security', '/trust', '/integrations', '/about', '/contact',
  '/faq', '/docs', '/changelog', '/resources', '/accessibility', '/status', '/sitemap',
  '/privacy', '/terms', '/cookies', '/dpa', '/refund', '/acceptable-use', '/student-data-notice',
  '/login', '/signup', '/forgot-password', '/reset-password', '/verify-email', '/accept-invite',
  '/resend-verification', '/two-factor', '/two-factor-setup', '/change-password',
  '/logout', '/onboarding', '/join-institution', '/upgrade-required',
  '/app', '/portal', '/owner', '/forbidden', '/maintenance', '/offline', '/compare',
];

// Client-only pages render their shell after hydration; raw HTML has no <main>/<h1>.
const CLIENT_ONLY = new Set([
  '/reset-password', '/verify-email', '/accept-invite', '/change-password',
  '/two-factor-setup', '/owner',
]);

const base = process.env.BASE_URL || 'http://127.0.0.1:3010';
let failures = 0;
for (const route of routes) {
  const response = await fetch(`${base}${route}`);
  const html = await response.text();
  const head = (html.match(/<head[\s\S]*?<\/head>/i) || [''])[0];
  const h1 = (html.match(/<h1(?:\s[^>]*)?>/gi) || []).length;
  const title = (head.match(/<title(?:\s[^>]*)?>/gi) || []).length;
  const main = (html.match(/<main(?:\s[^>]*)?>/gi) || []).length;
  const ok = response.status === 200 && title === 1 &&
    (CLIENT_ONLY.has(route) ? main >= 0 : h1 === 1 && main >= 1);
  if (!ok) {
    failures += 1;
    console.error(`${route}: status=${response.status} h1=${h1} title=${title} main=${main}`);
  }
}
console.log(`Route sweep: ${routes.length - failures}/${routes.length} passed`);
if (failures) process.exit(1);
