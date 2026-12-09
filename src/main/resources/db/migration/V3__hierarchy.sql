ALTER TABLE roles ADD COLUMN level INT NOT NULL DEFAULT 100;      -- plus petit = plus d'autorité
ALTER TABLE users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;

-- Droits propres à un utilisateur, en plus de ceux de son rôle
CREATE TABLE user_permissions (
    user_id UUID NOT NULL REFERENCES users(id),
    permission_id UUID NOT NULL REFERENCES permissions(id),
    PRIMARY KEY (user_id, permission_id)
);