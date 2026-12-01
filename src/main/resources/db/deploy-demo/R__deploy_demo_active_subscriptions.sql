-- Demo deployment only (deploy branch). Payments are not configured on Render, so no clinic administrator could buy a
-- plan and every administrative write would answer SUBSCRIPTION_REQUIRED. This gives each administrator an active
-- Enterprise plan (no quotas) for a year, and renews it when it is no longer active.
-- Flyway runs repeatable migrations again when their checksum changes; the timestamp below changes on every start,
-- so administrators registered after a deploy are covered on the next restart. Run at ${flyway:timestamp}.
INSERT INTO subscriptions_subscriptions
    (id, owner_user_id, plan_code, status, current_period_start, current_period_end, provider_subscription_id,
     created_at, updated_at)
SELECT gen_random_uuid(), u.id, 'ENTERPRISE', 'ACTIVE', now(), now() + interval '365 days', NULL, now(), now()
FROM identity_users u
WHERE u.role = 'CLINIC_ADMIN'
ON CONFLICT (owner_user_id) DO UPDATE
SET plan_code = 'ENTERPRISE',
    status = 'ACTIVE',
    current_period_start = now(),
    current_period_end = now() + interval '365 days',
    updated_at = now()
WHERE subscriptions_subscriptions.status <> 'ACTIVE'
   OR subscriptions_subscriptions.current_period_end <= now();
