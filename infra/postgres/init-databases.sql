-- Runs once, when the postgres volume is first created.
-- Database-per-service: no service can join or hold a foreign key into another service's tables.
CREATE DATABASE customer_db;
CREATE DATABASE restaurant_db;
CREATE DATABASE order_db;
CREATE DATABASE delivery_db;
