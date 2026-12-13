# Razorpay (test mode)

ClassSight uses **Razorpay Hosted Checkout**. Card and UPI details are
entered on Razorpay's page — they never touch the ClassSight app or
servers. Our backend only creates orders, verifies signatures and
activates plans after verification.

## Configuration

Keys live only in `.env` (never in code or the repo):

```env
RAZORPAY_KEY_ID=rzp_test_xxxxxxxxxxxx
RAZORPAY_KEY_SECRET=your_test_secret
RAZORPAY_WEBHOOK_SECRET=your_webhook_secret
RAZORPAY_LIVE_ENABLED=false
```

- Blank keys → the app shows **"Online payment is not set up yet"** and
  manual invoices remain the fallback.
- `rzp_live_*` keys are **refused** unless `RAZORPAY_LIVE_ENABLED=true`.
  Keep it `false` until go-live is approved.

## Getting test keys

1. Create a free account at https://dashboard.razorpay.com (test mode is
   the default for new accounts).
2. Settings → API Keys → Generate Key. Copy the Key ID and Key Secret
   into `.env`.
3. Settings → Webhooks → Add webhook:
   - URL: `https://<your-domain>/api/billing/webhook`
   - Secret: any strong random string — put the same value in
     `RAZORPAY_WEBHOOK_SECRET`.
   - Events: `payment.captured`, `payment.failed`.
4. Restart the backend container so the env vars are picked up.

## Flow

1. Institution admin opens **Workspace → Administration → Plan and
   billing → Pay online**, picks plan + 1/3/6/12 months.
2. `POST /api/billing/checkout` computes the amount **server-side**
   (price band × duration multiplier, GST when enabled) and creates a
   Razorpay order + a `payments` row.
3. The browser opens Razorpay Checkout (`checkout.js`).
4. On success the browser posts ids + signature to
   `POST /api/billing/verify`; the backend verifies
   `HMAC_SHA256(order_id|payment_id, key_secret)` and only then marks the
   payment PAID, writes the receipt invoice and activates/extends the
   subscription.
5. The webhook (`payment.captured`) performs the same activation —
   idempotent, so verify + webhook can both fire safely.

## Test cards

Use Razorpay test cards only, e.g. `4111 1111 1111 1111`, any future
expiry, any CVV. UPI test handles also work in test mode.

## Going live (later)

1. Complete Razorpay KYC and activate the account.
2. Generate **live** keys, set `RAZORPAY_LIVE_ENABLED=true`.
3. Update the webhook URL/secret for the live endpoint.
4. Re-run a small real transaction and confirm the webhook + receipt.
