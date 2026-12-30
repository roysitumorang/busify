-- lets an exclusion constraint compare a uuid (=) together with a range (&&)
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- text columns with this collation compare "Medan" and "MEDAN" as equal
CREATE COLLATION case_insensitive (provider = icu, locale = 'und-u-ks-level2', deterministic = false);
