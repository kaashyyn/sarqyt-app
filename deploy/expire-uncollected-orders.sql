-- Operational worker for the currently deployed API. Safe alongside the API worker.
-- Exposed timestamp columns store UTC without a time zone.
BEGIN;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '15s';
UPDATE orders AS o
SET status = 'NO_SHOW', closed_at = CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
FROM listings AS l
WHERE o.listing_id = l.id AND o.status = 'ACTIVE'
  AND l.pickup_to <= CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
RETURNING o.id, o.listing_id, o.status, o.closed_at;
COMMIT;
