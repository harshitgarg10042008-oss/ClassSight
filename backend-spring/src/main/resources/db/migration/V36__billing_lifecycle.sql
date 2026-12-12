-- Billing lifecycle: manual invoices, pause-a-month, renewal reminders,
-- usage warnings and grace-period read-only state.

ALTER TABLE public.subscriptions
  ADD COLUMN IF NOT EXISTS paused_until DATE,
  ADD COLUMN IF NOT EXISTS last_usage_warn_month VARCHAR(7),
  ADD COLUMN IF NOT EXISTS last_renewal_reminder_day INTEGER;

CREATE TABLE IF NOT EXISTS public.invoices (
  id BIGSERIAL PRIMARY KEY,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  invoice_number VARCHAR(40) NOT NULL,
  plan_key VARCHAR(40) NOT NULL,
  band_students INTEGER,
  mode VARCHAR(20) NOT NULL DEFAULT 'bundle',
  term VARCHAR(20) NOT NULL DEFAULT 'monthly',
  student_count INTEGER NOT NULL DEFAULT 0,
  subtotal_inr NUMERIC(12,2) NOT NULL DEFAULT 0,
  gst_inr NUMERIC(12,2) NOT NULL DEFAULT 0,
  total_inr NUMERIC(12,2) NOT NULL DEFAULT 0,
  period_month VARCHAR(7) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'ISSUED'
    CHECK (status IN ('ISSUED','PAID','VOID')),
  issued_at TIMESTAMP NOT NULL DEFAULT now(),
  due_at DATE,
  paid_at TIMESTAMP,
  paid_by VARCHAR(120),
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  UNIQUE (tenant_id, period_month, plan_key)
);
CREATE INDEX IF NOT EXISTS idx_invoices_tenant ON public.invoices(tenant_id, period_month);
