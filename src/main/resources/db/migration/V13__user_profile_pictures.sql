-- Profile image fields were added after V2 had already been applied to some databases.
ALTER TABLE users ADD COLUMN profile_picture BLOB;
ALTER TABLE users ADD COLUMN image_content_type VARCHAR(100);
