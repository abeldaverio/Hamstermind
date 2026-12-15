import type { Hamster } from '../schemas/hamster.js';

/**
 * Fixed mock data.
 *
 * Deliberately NOT clean. A fixture where every card has a short description
 * and an accent-free name hides the layout problems until Phase 2, so this set
 * carries, on purpose:
 *   - one very long description (card 4)
 *   - one name with accented characters and one with a long name (cards 2, 7)
 *   - one `likes: null`, which is what the data looks like before the dataset
 *     script has run its second pass (card 9)
 *   - one card with no tags at all (card 10)
 *
 * `image_url` points at picsum.photos rather than Instagram: the real CDN URLs
 * are signed and already expired, and C needs images that actually load to test
 * Coil. Same aspect ratio as the real cards.
 */
const img = (seed: string) => `https://picsum.photos/seed/${seed}/600/600`;
const post = (code: string) => `https://www.instagram.com/p/${code}/`;

export const MOCK_HAMSTERS: Hamster[] = [
  {
    id: '11111111-1111-4111-8111-111111111111',
    name: 'Hamster IG d0baa5',
    description: 'commission for a friend <3',
    artist: '@almarts27',
    image_url: img('hamster1'),
    source_url: post('C0j4nQ-rx4e'),
    rarity: 'legendary',
    likes: 8421,
    tags: ['art', 'commission'],
  },
  {
    id: '22222222-2222-4222-8222-222222222222',
    name: 'Hamster Café Crème',
    description: 'il est très fatigué aujourd’hui',
    artist: '@almarts27',
    image_url: img('hamster2'),
    source_url: post('C1k5oR-sy5f'),
    rarity: 'ultra-rare',
    likes: 3190,
    tags: ['sleepy', 'café'],
  },
  {
    id: '33333333-3333-4333-8333-333333333333',
    name: 'Hamster IG 7fe210',
    description: 'chaos mode engaged',
    artist: '@almarts27',
    image_url: img('hamster3'),
    source_url: post('C2l6pS-tz6g'),
    rarity: 'ultra-rare',
    likes: 2755,
    tags: ['chaos'],
  },
  {
    id: '44444444-4444-4444-8444-444444444444',
    name: 'Hamster IG 91ab3c',
    description:
      'this one started as a quick doodle during a lecture and somehow turned into a whole ' +
      'illustration, i kept adding little details in the background and now there are seven ' +
      'tiny hamsters hidden in it, can you find them all? the original sketch is still in my ' +
      'notebook somewhere, and honestly i think i prefer the rough version but people seemed ' +
      'to like this one so here it is, enjoy, and thank you for all the kind comments lately',
    artist: '@almarts27',
    image_url: img('hamster4'),
    source_url: post('C3m7qT-ua7h'),
    rarity: 'rare',
    likes: 1843,
    tags: ['art', 'detailed'],
  },
  {
    id: '55555555-5555-4555-8555-555555555555',
    name: 'Hamster IG 4c82de',
    description: 'monday',
    artist: '@almarts27',
    image_url: img('hamster5'),
    source_url: post('C4n8rU-vb8i'),
    rarity: 'rare',
    likes: 1502,
    tags: ['mood'],
  },
  {
    id: '66666666-6666-4666-8666-666666666666',
    name: 'Hamster IG a73f01',
    description: 'snack time',
    artist: '@almarts27',
    image_url: img('hamster6'),
    source_url: post('C5o9sV-wc9j'),
    rarity: 'common',
    likes: 940,
    tags: ['food'],
  },
  {
    id: '77777777-7777-4777-8777-777777777777',
    name: 'Hamster Who Has Seen Things And Will Not Elaborate Further',
    description: 'no comment',
    artist: '@almarts27',
    image_url: img('hamster7'),
    source_url: post('C6p0tW-xd0k'),
    rarity: 'common',
    likes: 812,
    tags: ['mood', 'meme'],
  },
  {
    id: '88888888-8888-4888-8888-888888888888',
    name: 'Hamster IG 2b5c99',
    description: 'wheel enthusiast',
    artist: '@almarts27',
    image_url: img('hamster8'),
    source_url: post('C7q1uX-ye1l'),
    rarity: 'common',
    likes: 655,
    tags: ['sport'],
  },
  {
    id: '99999999-9999-4999-8999-999999999999',
    name: 'Hamster IG e04a7b',
    description: 'untitled',
    artist: '@almarts27',
    image_url: img('hamster9'),
    source_url: post('C8r2vY-zf2m'),
    rarity: 'common',
    // null on purpose: this is what the data looks like before the dataset
    // script's second pass has filled the likes.
    likes: null,
    tags: ['sketch'],
  },
  {
    id: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa',
    name: 'Hamster IG 6d1f84',
    description: 'first post!',
    artist: '@almarts27',
    image_url: img('hamster10'),
    source_url: post('C9s3wZ-ag3n'),
    rarity: 'common',
    likes: 433,
    // No tags at all: the inventory must render an empty tag row.
    tags: [],
  },
];

export const MOCK_USER = {
  id: '7c9e6679-7425-40de-944b-e07fc1f90ae7',
  pseudo: 'gauthier',
  email: 'a@b.com',
};

export const MOCK_TOTAL_CARDS = 280;

/**
 * The per-rarity totals are the real distribution of the 280 committed cards
 * (140/84/42/14), not round numbers: they have to sum to MOCK_TOTAL_CARDS, and
 * `percent` has to equal owned/total. A test asserts both, because the last
 * drift here left `total: 280` next to a breakdown summing to 288.
 */
export const MOCK_COMPLETION = {
  owned: 120,
  total: MOCK_TOTAL_CARDS,
  percent: 42.9,
  by_rarity: {
    common: { owned: 78, total: 140 },
    rare: { owned: 30, total: 84 },
    'ultra-rare': { owned: 10, total: 42 },
    legendary: { owned: 2, total: 14 },
  },
};

/** A collection with a heavy duplicate (amount 7) and a few singles. */
export const MOCK_COLLECTION_ITEMS = MOCK_HAMSTERS.slice(0, 6).map((hamster, i) => ({
  hamster,
  amount: i === 3 ? 7 : i === 5 ? 3 : 1,
  first_obtained_at: `2026-11-${String(10 + i).padStart(2, '0')}T08:00:00Z`,
}));

/** 4 of the 9 slots filled, so the editor has to render empty ones too. */
export const MOCK_SHOWCASE = {
  title: 'My legendaries',
  slots: [
    { position: 1, hamster: MOCK_HAMSTERS[0]! },
    { position: 2, hamster: MOCK_HAMSTERS[1]! },
    { position: 5, hamster: MOCK_HAMSTERS[3]! },
    { position: 9, hamster: MOCK_HAMSTERS[4]! },
  ],
  score: 143,
};
