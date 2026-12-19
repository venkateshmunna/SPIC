import unittest

from database import build_database_url


class DatabaseConfigurationTests(unittest.TestCase):
    def test_postgres_url_uses_psycopg_and_requires_tls_by_default(self):
        url = build_database_url(
            "postgresql://synapse:secret@db.example.test/synapse"
        )

        self.assertEqual(url.drivername, "postgresql+psycopg")
        self.assertEqual(url.query["sslmode"], "require")
        self.assertEqual(url.database, "synapse")

    def test_legacy_postgres_scheme_is_normalized_and_keeps_query_options(self):
        url = build_database_url(
            "postgres://synapse:secret@db.example.test/synapse?sslmode=verify-full"
        )

        self.assertEqual(url.drivername, "postgresql+psycopg")
        self.assertEqual(url.query["sslmode"], "verify-full")

    def test_sqlite_url_is_unchanged(self):
        url = build_database_url("sqlite:///./synapse.db")

        self.assertEqual(url.drivername, "sqlite")
        self.assertEqual(url.database, "./synapse.db")


if __name__ == "__main__":
    unittest.main()
