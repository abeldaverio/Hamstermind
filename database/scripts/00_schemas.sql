CREATE TABLE "user"(
    "id" UUID NOT NULL,
    "email" VARCHAR(255) NOT NULL,
    "pseudo" VARCHAR(255) NOT NULL,
    "password" VARCHAR(255) NOT NULL
);
ALTER TABLE
    "user" ADD PRIMARY KEY("id");
ALTER TABLE
    "user" ADD CONSTRAINT "user_email_unique" UNIQUE("email");

CREATE TYPE rarity AS ENUM ('legendary', 'ultra-rare', 'rare', 'common');

CREATE TABLE "hamsters"(
    "id" UUID NOT NULL,
    "name" VARCHAR(255) NOT NULL,
    "description" TEXT NOT NULL,
    "artist" VARCHAR(255) NOT NULL,
    "url" TEXT NOT NULL,
    "source" TEXT NOT NULL,
    "rarity" rarity
);
ALTER TABLE
    "hamsters" ADD PRIMARY KEY("id");

CREATE TABLE "collection"(
    "user_id" UUID NOT NULL,
    "hamster_id" UUID NOT NULL,
    "amount" INTEGER NOT NULL,
    PRIMARY KEY ("user_id", "hamster_id")
);

ALTER TABLE "collection"
    ADD CONSTRAINT "collection_user_id_foreign"
    FOREIGN KEY ("user_id") REFERENCES "user"("id");

ALTER TABLE "collection"
    ADD CONSTRAINT "collection_hamster_id_foreign"
    FOREIGN KEY ("hamster_id") REFERENCES "hamsters"("id");
