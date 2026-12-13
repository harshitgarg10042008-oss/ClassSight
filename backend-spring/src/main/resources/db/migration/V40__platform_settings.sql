CREATE TABLE IF NOT EXISTS platform_settings (
    setting_key   VARCHAR(80) PRIMARY KEY,
    setting_value VARCHAR(500) NOT NULL,
    updated_at    TIMESTAMP    NOT NULL DEFAULT now(),
    updated_by    VARCHAR(80)
);

INSERT INTO platform_settings (setting_key, setting_value, updated_by) VALUES
    ('profit.running_cost_monthly', '15000', 'system'),
    ('profit.fee_pct',              '2.0',   'system'),
    ('profit.fee_gst_pct',          '18.0',  'system')
ON CONFLICT (setting_key) DO NOTHING;
