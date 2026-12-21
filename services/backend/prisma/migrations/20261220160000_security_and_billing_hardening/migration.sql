-- Hardening for wallet integrity, payment idempotency, and task claim uniqueness.

-- Prevent negative wallet balances at the database layer.
ALTER TABLE "Wallet" ADD CONSTRAINT "wallet_balance_non_negative" CHECK ("balance" >= 0);
ALTER TABLE "Wallet" ADD CONSTRAINT "wallet_beans_non_negative" CHECK ("beans" >= 0);

-- Enforce single-claim semantics for tasks (one-time tasks use taskType; daily uses DAILY_CHECKIN:YYYY-MM-DD).
ALTER TABLE "TaskClaim" ADD COLUMN IF NOT EXISTS "claimKey" TEXT;

UPDATE "TaskClaim"
SET "claimKey" = CASE
  WHEN "taskType" = 'DAILY_CHECKIN' THEN 'DAILY_CHECKIN:' || TO_CHAR("claimedAt" AT TIME ZONE 'UTC', 'YYYY-MM-DD')
  ELSE "taskType"::text
END
WHERE "claimKey" IS NULL;

-- Remove any historical duplicates before adding unique index (keeping earliest claim).
DELETE FROM "TaskClaim" a
USING "TaskClaim" b
WHERE a."userId" = b."userId"
  AND a."claimKey" = b."claimKey"
  AND (a."claimedAt" > b."claimedAt" OR (a."claimedAt" = b."claimedAt" AND a."id" > b."id"));

CREATE UNIQUE INDEX IF NOT EXISTS "TaskClaim_userId_claimKey_key" ON "TaskClaim" ("userId", "claimKey");

-- Prevent duplicate ledger credits for the same payment reference.
CREATE UNIQUE INDEX IF NOT EXISTS "CoinTransaction_payment_ref_unique"
  ON "CoinTransaction" ("reference", "type")
  WHERE "reference" LIKE 'payment:%';
