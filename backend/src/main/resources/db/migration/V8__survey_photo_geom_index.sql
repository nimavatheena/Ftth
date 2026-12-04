-- survey_photos.geom (where a photo was taken) was the only geometry column without a spatial index.
CREATE INDEX gix_sphotos_geom ON survey_photos USING gist (geom);
