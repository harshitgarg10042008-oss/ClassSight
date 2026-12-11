# ERP/LMS integrations (B4)

ClassSight provides generic outbound webhooks and paginated, read-only REST endpoints. No vendor-specific ERP/LMS connector is built or tested locally; CSV import/export is not currently exposed.

## Outbound webhooks

Create and manage destinations at `/admin/webhooks`. Supported events are `attendance.finalized`, `attendance.overridden`, and `student.consent_withdrawn`. Only minimized IDs and event metadata are sent. Test delivery is queued through `POST /admin/webhooks/{id}/ping`; recent attempts, response codes, retry state and generic errors are visible at `/admin/webhooks/{id}/deliveries`.

The generated signing secret is shown only once and encrypted at rest using the configured B3 `ENCRYPTION_MASTER_KEYS` envelope key. Rotation invalidates the previous secret. Never put a signing secret in source control or logs.

Requests contain:

- `X-ClassSight-Event`: event name
- `X-ClassSight-Delivery`: stable delivery ID (use it for receiver-side idempotency)
- `X-ClassSight-Timestamp`: Unix timestamp in seconds
- `X-ClassSight-Signature`: `t=<timestamp>,v1=<lowercase hex HMAC>`

The HMAC-SHA256 input is the timestamp, a dot, and the exact UTF-8 request body bytes. Verify the raw body before JSON parsing and use constant-time comparison. Reject timestamps outside a short acceptance window (for example five minutes), and store processed delivery IDs to prevent duplicate work.

```js
import { createHmac, timingSafeEqual } from 'node:crypto';

function verifyWebhook(rawBody, timestamp, signatureHeader, secret) {
  const [timestampPart, digestPart] = signatureHeader.split(',');
  if (timestampPart !== `t=${timestamp}` || !digestPart?.startsWith('v1=')) return false;
  const sent = Buffer.from(digestPart.slice(3), 'hex');
  const expected = createHmac('sha256', secret)
    .update(`${timestamp}.`, 'utf8')
    .update(rawBody)
    .digest();
  return sent.length === expected.length && timingSafeEqual(sent, expected);
}
```

Non-2xx responses and network errors are retried with bounded exponential backoff (maximum eight attempts). Redirects are disabled. `prod` accepts only HTTP(S) destinations whose resolved addresses are public; loopback, private, link-local, multicast, reserved and unresolved targets are rejected. Development requires an exact hostname in `WEBHOOK_DEV_ALLOWLIST` (defaults include `localhost`, `127.0.0.1`, `::1`, and `host.docker.internal` for local tests). Revalidate any destination after DNS changes. These controls do not make a malicious or compromised DNS provider safe; use a trusted receiver and egress firewall in production.

## External API keys

Administrators create and revoke keys at `/admin/api-keys`. A key is returned once in the `cs_live_...` format. Only its SHA-256 hash, short display prefix, scopes, last-used timestamp and revocation timestamp are retained. Send it in `X-API-Key`, never a URL or query parameter.

| Endpoint | Required scope |
|---|---|
| `GET /api/v1/external/students?page=0&size=100` | `read:students` |
| `GET /api/v1/external/attendance?page=0&size=100` | `read:attendance` |

Page numbering is zero-based; page size is limited to 1–200. Responses contain `content`, `page`, `size`, and `totalElements`. Each key is tenant-bound, requests are rate limited, every query filters by the key's tenant, and valid-key accesses (including denied scope/rate requests) are written to `api_key_access_log`. Revocation takes effect on the next request.

The admin integration screen is `/app/admin/integrations`. It does not configure or send data to any named ERP/LMS vendor.
