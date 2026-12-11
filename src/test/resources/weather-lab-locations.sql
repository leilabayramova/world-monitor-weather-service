CREATE SCHEMA weather_lab;

CREATE TABLE weather_lab.weather_locations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    city varchar(100) NOT NULL,
    country_code varchar(2) NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    enabled boolean NOT NULL
);

INSERT INTO weather_lab.weather_locations (city, country_code, latitude, longitude, enabled)
VALUES ('Baku', 'AZ', 40.4093, 49.8671, true),
       ('Tbilisi', 'GE', 41.7151, 44.8271, false),
       ('Batumi', 'GE', 41.6168, 41.6367, true);
