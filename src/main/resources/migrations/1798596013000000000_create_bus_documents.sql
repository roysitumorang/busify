CREATE TABLE bus_documents (
    id uuid NOT NULL PRIMARY KEY DEFAULT uuidv7()
    , bus_id uuid NOT NULL REFERENCES buses (id)
    , document_type text NOT NULL
    , document_number text COLLATE case_insensitive NOT NULL
    , issued_on date NOT NULL
    , expires_on date NOT NULL
    , created_by uuid REFERENCES users (id)
    , created_at bigint NOT NULL
    , updated_by uuid REFERENCES users (id)
    , updated_at bigint NOT NULL
    -- soft deletion: a deleted row leaves every list, but what refers to it stays readable
    , deleted_by uuid REFERENCES users (id)
    , deleted_at bigint
    , CONSTRAINT bus_documents_document_type_check CHECK (document_type IN ('stnk', 'kir', 'insurance', 'route_permit'))
    , CONSTRAINT bus_documents_dates_check CHECK (expires_on >= issued_on)
);

CREATE INDEX bus_documents_bus_id_idx ON bus_documents (bus_id, document_type, expires_on) WHERE deleted_at IS NULL;
CREATE INDEX bus_documents_expires_on_idx ON bus_documents (expires_on) WHERE deleted_at IS NULL;
