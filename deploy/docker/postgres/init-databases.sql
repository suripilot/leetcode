-- Runs once on first postgres start (docker-entrypoint-initdb.d).
-- One database per service; Flyway creates its own schema inside each database.
CREATE DATABASE ldb_identity;
CREATE DATABASE ldb_rbac;
CREATE DATABASE ldb_learning;
CREATE DATABASE ldb_visualization;
CREATE DATABASE ldb_execution;
CREATE DATABASE ldb_progress;
CREATE DATABASE ldb_notification;
CREATE DATABASE ldb_analytics;