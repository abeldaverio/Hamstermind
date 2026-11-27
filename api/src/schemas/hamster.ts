import { z } from '@hono/zod-openapi';

export const RaritySchema = z
  .enum(['common', 'rare', 'ultra-rare', 'legendary'])
  .openapi('Rarity', { example: 'legendary' });

/**
 * A card, as every endpoint returns it.
 *
 * Column translation: `hamsters.url` -> `image_url`, `hamsters.source` ->
 * `source_url`. The CDN URL IS exposed: we deliberately store no local copy of
 * the images, the app loads them straight from Instagram, and the URLs are
 * refreshed by re-running the dataset script when they expire (~4 days,
 * PLAN.md section 10).
 */
export const HamsterSchema = z
  .object({
    id: z.uuid(),
    name: z.string(),
    description: z.string(),
    artist: z.string().openapi({ example: 'almarts27' }),
    image_url: z.string().openapi({
      description:
        'Signed Instagram CDN URL, valid about 4 days. Treat a 403 as "the dataset needs refreshing", not as a bug.',
    }),
    source_url: z.string().openapi({
      description: 'The original Instagram post.',
      example: 'https://www.instagram.com/p/XXXXXXXXXXX/',
    }),
    rarity: RaritySchema,
    // Nullable: the column is filled by a second pass of the dataset script
    // (issue #4). Declaring it non-nullable blows serialisation up on real data.
    likes: z.number().int().nullable(),
    tags: z.array(z.string()),
  })
  .openapi('Hamster');

export type Hamster = z.infer<typeof HamsterSchema>;

/**
 * The shared example card. Reused by every `example` in the spec and by the
 * mock fixtures, so the two can never drift apart.
 */
export const HAMSTER_EXAMPLE: Hamster = {
  id: '0f1d2c3b-4a59-4687-9c2d-1e0f8a7b6c5d',
  name: 'Hamster IG d0baa5',
  description: 'commission for a friend <3',
  artist: '@almarts27',
  image_url: 'https://scontent-icn2-1.cdninstagram.com/v/t51.29350-15/placeholder.jpg',
  source_url: 'https://www.instagram.com/p/C0j4nQ-rx4e/',
  rarity: 'ultra-rare',
  likes: 1843,
  tags: ['art', 'commission'],
};
