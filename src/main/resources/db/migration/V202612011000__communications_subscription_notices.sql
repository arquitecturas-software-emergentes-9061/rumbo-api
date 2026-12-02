-- Communications: notices of subscriptions are identified by the payment order that produced them, so a lost one can
-- be recovered without repeating the others. Notices created before this migration have no identity: the job that
-- recovers them ignores the payments before this instant.
CREATE TABLE communications_subscription_notice_cutoff (
    singleton        boolean     PRIMARY KEY DEFAULT true CHECK (singleton),
    identified_since timestamptz NOT NULL
);
INSERT INTO communications_subscription_notice_cutoff (identified_since) VALUES (now());

-- Paid orders by date, read by that job.
CREATE INDEX ix_subscriptions_payment_orders_paid ON subscriptions_payment_orders (paid_at) WHERE status = 'PAID';
