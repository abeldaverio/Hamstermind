-- Ensure your table exists first (or let your schema creation script handle it)
-- Then bulk import the CSV data:
COPY "hamsters"("id", "name", "description", "artist", "url", "source", "rarity", "likes")
FROM '/csv_data/hamsters.csv'
DELIMITER ','
CSV HEADER;
