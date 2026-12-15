-- FIX 6 Phase 3: Editable owner costs & removal of assumed Rs 15,000 default.

CREATE TABLE IF NOT EXISTS public.owner_costs (
    id            bigserial PRIMARY KEY,
    name          varchar(64)    NOT NULL,
    amount_inr    numeric(12, 2) NOT NULL CHECK (amount_inr >= 0),
    period        varchar(16)    NOT NULL CHECK (period IN ('MONTHLY', 'YEARLY', 'ONE_TIME')),
    spread_months integer        NOT NULL DEFAULT 12 CHECK (spread_months >= 1),
    start_date    date           NOT NULL,
    end_date      date,
    note          varchar(500),
    is_example    boolean        NOT NULL DEFAULT false,
    created_by    bigint,
    created_at    timestamptz    NOT NULL DEFAULT now(),
    updated_at    timestamptz    NOT NULL DEFAULT now()
);

-- Remove the old planner estimate (Rs 15,000/mo) so nothing is assumed.
DELETE FROM public.platform_settings
 WHERE setting_key = 'profit.running_cost_monthly';
