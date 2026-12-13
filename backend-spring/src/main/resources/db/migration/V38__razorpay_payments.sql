-- Razorpay test-mode payments: checkout orders, signature-verified
-- activation, idempotent webhook handling.

CREATE TABLE IF NOT EXISTS public.payments (
  id BIGSERIAL PRIMARY KEY,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  plan_key VARCHAR(40) NOT NULL,
  months INTEGER NOT NULL DEFAULT 1,
  student_count INTEGER NOT NULL DEFAULT 0,
  amount_inr NUMERIC(12,2) NOT NULL DEFAULT 0,
  amount_paise BIGINT NOT NULL DEFAULT 0,
  currency VARCHAR(8) NOT NULL DEFAULT 'INR',
  razorpay_order_id VARCHAR(64),
  razorpay_payment_id VARCHAR(64),
  status VARCHAR(16) NOT NULL DEFAULT 'CREATED'
    CHECK (status IN ('CREATED','PAID','FAILED')),
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  paid_at TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_order_id
  ON public.payments(razorpay_order_id) WHERE razorpay_order_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_payments_tenant ON public.payments(tenant_id, created_at DESC);
