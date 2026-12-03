CREATE EXTENSION IF NOT EXISTS pgcrypto;
CREATE EXTENSION IF NOT EXISTS citext;

CREATE TYPE tx_provided_by AS ENUM ('manual', 'toyota_dealership', 'mr_lube');
COMMENT ON TYPE tx_provided_by IS 'Who reported a tx, e.g. mr_lube. Selects the TxProvider and its allowed traits';

CREATE TYPE tx_entry_type AS ENUM ('spend', 'fund');
COMMENT ON TYPE tx_entry_type IS 'spend = money paid out, fund = money received';

CREATE FUNCTION set_updated_at() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$;
COMMENT ON FUNCTION set_updated_at() IS 'BEFORE UPDATE trigger that sets updated_at on every table';

CREATE FUNCTION random_public_id() RETURNS bigint
    LANGUAGE sql VOLATILE AS
$$
SELECT ('x' || encode(gen_random_bytes(8), 'hex'))::bit(64)::bigint;
$$;
COMMENT ON FUNCTION random_public_id() IS 'Random 64-bit public_id with no link to id, e.g. -4100862378196563813';
