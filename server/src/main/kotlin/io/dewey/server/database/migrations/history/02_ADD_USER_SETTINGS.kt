package io.dewey.server.database.migrations.history

import io.dewey.server.database.migrations.SqlMigration

class `02_ADD_USER_SETTINGS` :
    SqlMigration(
        """CREATE TABLE IF NOT EXISTS user_settings (user_id BINARY(16) NOT NULL PRIMARY KEY, whole_book_progress BOOLEAN DEFAULT 0 NOT NULL, CONSTRAINT fk_user_settings_user_id__id FOREIGN KEY (user_id) REFERENCES "user"(id) ON DELETE CASCADE ON UPDATE RESTRICT)""",
    )
