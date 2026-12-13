--
-- PostgreSQL database dump
--

\restrict logbook

-- Dumped from database version 18.7 (Debian 18.7-1.pgdg13+5)
-- Dumped by pg_dump version 18.7 (Debian 18.7-1.pgdg13+5)

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: citext; Type: EXTENSION; Schema: -; Owner: -
--

CREATE EXTENSION IF NOT EXISTS citext WITH SCHEMA public;


--
-- Name: EXTENSION citext; Type: COMMENT; Schema: -; Owner: -
--

COMMENT ON EXTENSION citext IS 'data type for case-insensitive character strings';


--
-- Name: pgcrypto; Type: EXTENSION; Schema: -; Owner: -
--

CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA public;


--
-- Name: EXTENSION pgcrypto; Type: COMMENT; Schema: -; Owner: -
--

COMMENT ON EXTENSION pgcrypto IS 'cryptographic functions';


--
-- Name: tx_entry_type; Type: TYPE; Schema: public; Owner: -
--

CREATE TYPE public.tx_entry_type AS ENUM (
    'spend',
    'fund'
);


--
-- Name: TYPE tx_entry_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TYPE public.tx_entry_type IS 'spend = money paid out, fund = money received';


--
-- Name: random_public_id(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.random_public_id() RETURNS bigint
    LANGUAGE sql
    AS $$
SELECT ('x' || encode(gen_random_bytes(8), 'hex'))::bit(64)::bigint;
$$;


--
-- Name: FUNCTION random_public_id(); Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON FUNCTION public.random_public_id() IS 'Random 64-bit public_id with no link to id, e.g. -4100862378196563813';


--
-- Name: set_updated_at(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.set_updated_at() RETURNS trigger
    LANGUAGE plpgsql
    AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$;


--
-- Name: FUNCTION set_updated_at(); Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON FUNCTION public.set_updated_at() IS 'BEFORE UPDATE trigger that sets updated_at on every table';


SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: api_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.api_tokens (
    id bigint NOT NULL,
    public_id bigint DEFAULT public.random_public_id() NOT NULL,
    user_id bigint NOT NULL,
    name text NOT NULL,
    token_hash text NOT NULL,
    token_last4 text NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT api_tokens_name_check CHECK (((char_length(name) >= 1) AND (char_length(name) <= 100))),
    CONSTRAINT api_tokens_token_hash_check CHECK ((token_hash ~ '^[0-9a-f]{64}$'::text)),
    CONSTRAINT api_tokens_token_last4_check CHECK ((token_last4 ~ '^[0-9a-f]{4}$'::text))
);


--
-- Name: TABLE api_tokens; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.api_tokens IS 'A bearer token that a script sends in place of the session cookie. Stores the hash, never the token';


--
-- Name: COLUMN api_tokens.id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.id IS 'Internal key for joins. Never shown in the API';


--
-- Name: COLUMN api_tokens.public_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';


--
-- Name: COLUMN api_tokens.user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.user_id IS 'Owner. The token acts as this user';


--
-- Name: COLUMN api_tokens.name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.name IS 'Picked by the user, 1 to 100 characters, e.g. Home script';


--
-- Name: COLUMN api_tokens.token_hash; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.token_hash IS 'SHA-256 of the token as 64 hex characters. The token itself is never stored';


--
-- Name: COLUMN api_tokens.token_last4; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.token_last4 IS 'Last 4 characters of the token, so a user can match a leaked token to its row';


--
-- Name: COLUMN api_tokens.expires_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.expires_at IS 'The token fails from this time on. Picked by the caller, at most 365 days';


--
-- Name: COLUMN api_tokens.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.created_at IS 'When the row was inserted';


--
-- Name: COLUMN api_tokens.updated_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.api_tokens.updated_at IS 'When the row last changed. Set by set_updated_at()';


--
-- Name: api_tokens_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.api_tokens ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.api_tokens_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: logbooks; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.logbooks (
    id bigint NOT NULL,
    public_id bigint DEFAULT public.random_public_id() NOT NULL,
    user_id bigint NOT NULL,
    name text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    is_default boolean DEFAULT false NOT NULL
);


--
-- Name: TABLE logbooks; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.logbooks IS 'One per maintained thing, e.g. Toyota Sienna';


--
-- Name: COLUMN logbooks.id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks.id IS 'Internal key for joins. Never shown in the API';


--
-- Name: COLUMN logbooks.public_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';


--
-- Name: COLUMN logbooks.user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks.user_id IS 'Owner. Deleting the user deletes the logbook';


--
-- Name: COLUMN logbooks.name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks.name IS 'e.g. Toyota Sienna';


--
-- Name: COLUMN logbooks.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks.created_at IS 'When the row was inserted';


--
-- Name: COLUMN logbooks.updated_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks.updated_at IS 'When the row last changed. Set by set_updated_at()';


--
-- Name: COLUMN logbooks.is_default; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks.is_default IS 'The logbook that the dashboard opens. At most one per user';


--
-- Name: logbooks_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.logbooks ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.logbooks_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: logbooks_tags; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.logbooks_tags (
    logbook_id bigint NOT NULL,
    tag_id bigint NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);


--
-- Name: TABLE logbooks_tags; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.logbooks_tags IS 'Which tags a logbook has. Many to many';


--
-- Name: COLUMN logbooks_tags.logbook_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks_tags.logbook_id IS 'Deleting the logbook removes its tags';


--
-- Name: COLUMN logbooks_tags.tag_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks_tags.tag_id IS 'Deleting the tag removes it from every logbook';


--
-- Name: COLUMN logbooks_tags.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks_tags.created_at IS 'When the tag was added';


--
-- Name: COLUMN logbooks_tags.updated_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.logbooks_tags.updated_at IS 'When the row last changed. Set by set_updated_at()';


--
-- Name: providers; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.providers (
    id bigint NOT NULL,
    public_id bigint DEFAULT public.random_public_id() NOT NULL,
    key text NOT NULL,
    name text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    CONSTRAINT providers_key_check CHECK ((key ~ '^[a-z0-9]+(_[a-z0-9]+)*$'::text))
);


--
-- Name: TABLE providers; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.providers IS 'A business or a person that writes txs, e.g. Mr. Lube. The code holds the trait set of each key';


--
-- Name: COLUMN providers.id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.providers.id IS 'Internal key for joins. Never shown in the API';


--
-- Name: COLUMN providers.public_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.providers.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';


--
-- Name: COLUMN providers.key; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.providers.key IS 'Stable name in the API and the code, e.g. mr_lube. Never changes';


--
-- Name: COLUMN providers.name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.providers.name IS 'Display name, e.g. Mr. Lube';


--
-- Name: COLUMN providers.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.providers.created_at IS 'When the row was inserted';


--
-- Name: COLUMN providers.updated_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.providers.updated_at IS 'When the row last changed. Set by set_updated_at()';


--
-- Name: providers_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.providers ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.providers_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: tags; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.tags (
    id bigint NOT NULL,
    name public.citext NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    public_id bigint DEFAULT public.random_public_id() NOT NULL,
    user_id bigint NOT NULL,
    is_global_tag boolean DEFAULT false NOT NULL,
    CONSTRAINT tags_is_global_tag_check CHECK ((is_global_tag = (user_id = 999)))
);


--
-- Name: TABLE tags; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.tags IS 'A label that a user puts on their own logbooks, e.g. Boat trailer. The System Seed User (999) owns the global tags';


--
-- Name: COLUMN tags.id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tags.id IS 'Internal key for joins. Never shown in the API';


--
-- Name: COLUMN tags.name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tags.name IS 'Unique per owner, case-insensitive, e.g. Car';


--
-- Name: COLUMN tags.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tags.created_at IS 'When the row was inserted';


--
-- Name: COLUMN tags.updated_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tags.updated_at IS 'When the row last changed. Set by set_updated_at()';


--
-- Name: COLUMN tags.public_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tags.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';


--
-- Name: COLUMN tags.user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tags.user_id IS 'Owner. Deleting the user deletes the tag. 999 is the System Seed User, who owns the global tags';


--
-- Name: COLUMN tags.is_global_tag; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tags.is_global_tag IS 'Every user can see and use the tag. True exactly when user_id is 999';


--
-- Name: tags_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.tags ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.tags_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: txs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.txs (
    id bigint NOT NULL,
    public_id bigint DEFAULT public.random_public_id() NOT NULL,
    logbook_id bigint NOT NULL,
    entry_type public.tx_entry_type NOT NULL,
    total_amount numeric(19,4) NOT NULL,
    currency_code character(3) DEFAULT 'CAD'::bpchar NOT NULL,
    payload jsonb DEFAULT '{}'::jsonb NOT NULL,
    occurred_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    provider_id bigint NOT NULL,
    origin_provider_id bigint NOT NULL,
    title text,
    body text,
    meta jsonb DEFAULT '{}'::jsonb NOT NULL,
    external_id text,
    deleted_at timestamp with time zone,
    deleted_by_user_id bigint,
    CONSTRAINT txs_currency_code_check CHECK ((currency_code ~ '^[A-Z]{3}$'::text)),
    CONSTRAINT txs_external_id_check CHECK (((length(external_id) >= 1) AND (length(external_id) <= 255))),
    CONSTRAINT txs_meta_check CHECK ((jsonb_typeof(meta) = 'object'::text)),
    CONSTRAINT txs_payload_check CHECK ((jsonb_typeof(payload) = 'object'::text)),
    CONSTRAINT txs_total_amount_check CHECK ((total_amount >= (0)::numeric))
);


--
-- Name: TABLE txs; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.txs IS 'One maintenance event or payment, e.g. a Mr. Lube oil change';


--
-- Name: COLUMN txs.id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.id IS 'Internal key for joins. Never shown in the API';


--
-- Name: COLUMN txs.public_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.public_id IS 'Random ID for URLs, sent as Crockford base32, e.g. 3NQ8ZK4T1W0VX';


--
-- Name: COLUMN txs.logbook_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.logbook_id IS 'Deleting the logbook deletes its txs';


--
-- Name: COLUMN txs.entry_type; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.entry_type IS 'spend or fund';


--
-- Name: COLUMN txs.total_amount; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.total_amount IS 'Whole amount, never negative, e.g. 129.9900. See docs/arch-decision-record/db-money.md';


--
-- Name: COLUMN txs.currency_code; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.currency_code IS 'ISO 4217, e.g. CAD';


--
-- Name: COLUMN txs.payload; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.payload IS 'Trait bag, e.g. {"odometer":{"km":85000},"oil_change":{"viscosity":"0W-20","filter_replaced":true}}';


--
-- Name: COLUMN txs.occurred_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.occurred_at IS 'When the work was done, e.g. a tire change logged a month later';


--
-- Name: COLUMN txs.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.created_at IS 'When the row was inserted';


--
-- Name: COLUMN txs.updated_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.updated_at IS 'When the row last changed. Set by set_updated_at()';


--
-- Name: COLUMN txs.provider_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.provider_id IS 'Provider of the current version, e.g. manual. Limits the trait keys of payload';


--
-- Name: COLUMN txs.origin_provider_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.origin_provider_id IS 'Provider that wrote the tx first, e.g. mr_lube. Never changes';


--
-- Name: COLUMN txs.title; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.title IS 'Short label, e.g. Oil change. 1 to 200 characters';


--
-- Name: COLUMN txs.body; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.body IS 'Free text, e.g. Rear wiper blade is worn. Up to 5,000 characters';


--
-- Name: COLUMN txs.meta; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.meta IS 'The caller''s own flat strings, e.g. {"bay":"3"}. The API never reads it';


--
-- Name: COLUMN txs.external_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.external_id IS 'The provider''s own ID, e.g. ML-44812. Unique per logbook and origin provider';


--
-- Name: COLUMN txs.deleted_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.deleted_at IS 'When the owner deleted the tx. Null while it is live';


--
-- Name: COLUMN txs.deleted_by_user_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.txs.deleted_by_user_id IS 'Who deleted the tx. Null when it is live or when that user is gone';


--
-- Name: txs_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.txs ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.txs_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id bigint NOT NULL,
    public_url_slug text NOT NULL,
    google_subject text NOT NULL,
    email public.citext NOT NULL,
    display_name text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);


--
-- Name: TABLE users; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.users IS 'A person who signs in with Google, e.g. Sam';


--
-- Name: COLUMN users.id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.id IS 'Internal key for joins. Never shown in the API';


--
-- Name: COLUMN users.public_url_slug; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.public_url_slug IS 'Account name in public URLs, e.g. sam-stevens. A random 16-char default until the user picks one';


--
-- Name: COLUMN users.google_subject; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.google_subject IS 'Google OIDC sub claim, e.g. 110169484474386276334. Never changes';


--
-- Name: COLUMN users.email; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.email IS 'From the Google ID token, e.g. sam@example.com';


--
-- Name: COLUMN users.display_name; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.display_name IS 'From the Google ID token, e.g. Sam Stevens';


--
-- Name: COLUMN users.created_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.created_at IS 'When the row was inserted';


--
-- Name: COLUMN users.updated_at; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.users.updated_at IS 'When the row last changed. Set by set_updated_at()';


--
-- Name: users_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

ALTER TABLE public.users ALTER COLUMN id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.users_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);


--
-- Name: api_tokens api_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_tokens
    ADD CONSTRAINT api_tokens_pkey PRIMARY KEY (id);


--
-- Name: api_tokens api_tokens_public_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_tokens
    ADD CONSTRAINT api_tokens_public_id_key UNIQUE (public_id);


--
-- Name: api_tokens api_tokens_token_hash_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_tokens
    ADD CONSTRAINT api_tokens_token_hash_key UNIQUE (token_hash);


--
-- Name: logbooks logbooks_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logbooks
    ADD CONSTRAINT logbooks_pkey PRIMARY KEY (id);


--
-- Name: logbooks logbooks_public_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logbooks
    ADD CONSTRAINT logbooks_public_id_key UNIQUE (public_id);


--
-- Name: logbooks_tags logbooks_tags_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logbooks_tags
    ADD CONSTRAINT logbooks_tags_pkey PRIMARY KEY (logbook_id, tag_id);


--
-- Name: providers providers_key_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.providers
    ADD CONSTRAINT providers_key_key UNIQUE (key);


--
-- Name: providers providers_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.providers
    ADD CONSTRAINT providers_pkey PRIMARY KEY (id);


--
-- Name: providers providers_public_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.providers
    ADD CONSTRAINT providers_public_id_key UNIQUE (public_id);


--
-- Name: tags tags_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.tags
    ADD CONSTRAINT tags_pkey PRIMARY KEY (id);


--
-- Name: txs txs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.txs
    ADD CONSTRAINT txs_pkey PRIMARY KEY (id);


--
-- Name: txs txs_public_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.txs
    ADD CONSTRAINT txs_public_id_key UNIQUE (public_id);


--
-- Name: users users_email_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_email_key UNIQUE (email);


--
-- Name: users users_google_subject_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_google_subject_key UNIQUE (google_subject);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: users users_public_url_slug_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_public_url_slug_key UNIQUE (public_url_slug);


--
-- Name: api_tokens_user_created_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX api_tokens_user_created_idx ON public.api_tokens USING btree (user_id, created_at DESC, id DESC);


--
-- Name: logbooks_one_default_per_user; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX logbooks_one_default_per_user ON public.logbooks USING btree (user_id) WHERE is_default;


--
-- Name: logbooks_tags_tag_id_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX logbooks_tags_tag_id_idx ON public.logbooks_tags USING btree (tag_id);


--
-- Name: logbooks_user_created_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX logbooks_user_created_idx ON public.logbooks USING btree (user_id, created_at DESC, id DESC);


--
-- Name: logbooks_user_id_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX logbooks_user_id_idx ON public.logbooks USING btree (user_id);


--
-- Name: tags_public_id_key; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX tags_public_id_key ON public.tags USING btree (public_id);


--
-- Name: tags_user_id_name_key; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX tags_user_id_name_key ON public.tags USING btree (user_id, name);


--
-- Name: txs_logbook_external_id_origin_provider_key; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX txs_logbook_external_id_origin_provider_key ON public.txs USING btree (logbook_id, external_id, origin_provider_id);


--
-- Name: txs_logbook_occurred_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX txs_logbook_occurred_idx ON public.txs USING btree (logbook_id, occurred_at DESC, id DESC);


--
-- Name: txs_payload_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX txs_payload_idx ON public.txs USING gin (payload);


--
-- Name: api_tokens api_tokens_set_updated_at; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER api_tokens_set_updated_at BEFORE UPDATE ON public.api_tokens FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();


--
-- Name: logbooks logbooks_set_updated_at; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER logbooks_set_updated_at BEFORE UPDATE ON public.logbooks FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();


--
-- Name: logbooks_tags logbooks_tags_set_updated_at; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER logbooks_tags_set_updated_at BEFORE UPDATE ON public.logbooks_tags FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();


--
-- Name: providers providers_set_updated_at; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER providers_set_updated_at BEFORE UPDATE ON public.providers FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();


--
-- Name: tags tags_set_updated_at; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER tags_set_updated_at BEFORE UPDATE ON public.tags FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();


--
-- Name: txs txs_set_updated_at; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER txs_set_updated_at BEFORE UPDATE ON public.txs FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();


--
-- Name: users users_set_updated_at; Type: TRIGGER; Schema: public; Owner: -
--

CREATE TRIGGER users_set_updated_at BEFORE UPDATE ON public.users FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();


--
-- Name: api_tokens api_tokens_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.api_tokens
    ADD CONSTRAINT api_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: logbooks_tags logbooks_tags_logbook_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logbooks_tags
    ADD CONSTRAINT logbooks_tags_logbook_id_fkey FOREIGN KEY (logbook_id) REFERENCES public.logbooks(id) ON DELETE CASCADE;


--
-- Name: logbooks_tags logbooks_tags_tag_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logbooks_tags
    ADD CONSTRAINT logbooks_tags_tag_id_fkey FOREIGN KEY (tag_id) REFERENCES public.tags(id) ON DELETE CASCADE;


--
-- Name: logbooks logbooks_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.logbooks
    ADD CONSTRAINT logbooks_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: tags tags_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.tags
    ADD CONSTRAINT tags_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: txs txs_deleted_by_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.txs
    ADD CONSTRAINT txs_deleted_by_user_id_fkey FOREIGN KEY (deleted_by_user_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: txs txs_logbook_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.txs
    ADD CONSTRAINT txs_logbook_id_fkey FOREIGN KEY (logbook_id) REFERENCES public.logbooks(id) ON DELETE CASCADE;


--
-- Name: txs txs_origin_provider_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.txs
    ADD CONSTRAINT txs_origin_provider_id_fkey FOREIGN KEY (origin_provider_id) REFERENCES public.providers(id);


--
-- Name: txs txs_provider_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.txs
    ADD CONSTRAINT txs_provider_id_fkey FOREIGN KEY (provider_id) REFERENCES public.providers(id);


--
-- PostgreSQL database dump complete
--

\unrestrict logbook

