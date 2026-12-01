import { beforeAll, describe, expect, it } from 'vitest';
import { createApp } from '../src/app.js';

type Operation = {
  operationId?: string;
  security?: unknown[];
  responses: Record<string, { content?: Record<string, { schema?: unknown; example?: unknown }> }>;
};
type Spec = {
  openapi: string;
  paths: Record<string, Record<string, Operation>>;
  components: { schemas: Record<string, unknown>; securitySchemes?: Record<string, unknown> };
};

const METHODS = ['get', 'post', 'put', 'patch', 'delete'] as const;

let spec: Spec;

/** Every (path, method) pair declared in the document. */
function operations(): [string, string, Operation][] {
  const out: [string, string, Operation][] = [];
  for (const [path, item] of Object.entries(spec.paths)) {
    for (const method of METHODS) {
      const op = item[method];
      if (op) out.push([path, method, op]);
    }
  }
  return out;
}

beforeAll(async () => {
  const res = await createApp().request('/openapi.json');
  expect(res.status).toBe(200);
  spec = (await res.json()) as Spec;
});

describe('the frozen OpenAPI contract', () => {
  it('is OpenAPI 3.1', () => {
    expect(spec.openapi).toBe('3.1.0');
  });

  it('declares exactly the 12 endpoints of the frozen contract', () => {
    const declared = operations()
      .map(([path, method]) => `${method.toUpperCase()} ${path}`)
      .sort();
    expect(declared).toEqual(
      [
        'POST /auth/register',
        'POST /auth/login',
        'GET /me',
        'PATCH /me',
        'DELETE /me',
        'GET /hamsters',
        'GET /hamsters/{id}',
        'GET /me/collection',
        'POST /me/packs/open',
        'PUT /me/showcase',
        'DELETE /me/showcase/{position}',
        'GET /users/{pseudo}',
      ].sort(),
    );
  });

  it('leaves the 3 public endpoints unauthenticated and protects the other 9', () => {
    const PUBLIC = new Set(['POST /auth/register', 'POST /auth/login', 'GET /users/{pseudo}']);
    for (const [path, method, op] of operations()) {
      const key = `${method.toUpperCase()} ${path}`;
      if (PUBLIC.has(key)) {
        expect(op.security, `${key} must be public`).toBeUndefined();
      } else {
        expect(op.security, `${key} must require a token`).toEqual([{ bearerAuth: [] }]);
      }
    }
  });

  it('declares the bearerAuth scheme as JWT', () => {
    expect(spec.components.securitySchemes?.bearerAuth).toEqual({
      type: 'http',
      scheme: 'bearer',
      bearerFormat: 'JWT',
    });
  });

  it('gives every operation a stable operationId, all distinct', () => {
    const ids = operations().map(([, , op]) => op.operationId);
    expect(ids.every((id) => typeof id === 'string' && id.length > 0)).toBe(true);
    expect(new Set(ids).size).toBe(ids.length);
  });

  it('references the single Error component on every error response', () => {
    for (const [path, method, op] of operations()) {
      for (const [status, response] of Object.entries(op.responses)) {
        if (Number(status) < 400) continue;
        const schema = response.content?.['application/json']?.schema as
          | { $ref?: string }
          | undefined;
        expect(schema?.$ref, `${method.toUpperCase()} ${path} -> ${status}`).toBe(
          '#/components/schemas/Error',
        );
      }
    }
  });

  it('carries a complete example on every 200/201', () => {
    for (const [path, method, op] of operations()) {
      for (const status of ['200', '201']) {
        const response = op.responses[status];
        if (!response) continue;
        const media = response.content?.['application/json'];
        const schema = media?.schema as { $ref?: string } | undefined;
        const hasExample =
          media?.example !== undefined ||
          (schema?.$ref !== undefined &&
            (spec.components.schemas[schema.$ref.split('/').pop() as string] as
              | { example?: unknown }
              | undefined)?.example !== undefined);
        expect(hasExample, `${method.toUpperCase()} ${path} -> ${status} needs an example`).toBe(
          true,
        );
      }
    }
  });

  it('reuses the shared schemas as components rather than inlining them', () => {
    for (const name of ['Hamster', 'Completion', 'Error', 'ShowcaseSlot', 'Showcase', 'Me']) {
      expect(spec.components.schemas, `component ${name}`).toHaveProperty(name);
    }
  });

  it('bounds page_size in the spec, visibly to the client', () => {
    const query = (spec.paths['/hamsters']?.get as unknown as {
      parameters?: { name: string; schema?: { maximum?: number; default?: number } }[];
    }).parameters;
    const pageSize = query?.find((p) => p.name === 'page_size');
    expect(pageSize?.schema?.maximum).toBe(100);
    expect(pageSize?.schema?.default).toBe(50);
  });

  it('contains nothing out of scope: no currency, no trading, no duelling', () => {
    const text = JSON.stringify(spec).toLowerCase();
    for (const word of ['currency', 'coin', 'shop', 'trade', 'duel', 'battle']) {
      expect(text, `"${word}" must not appear in the contract`).not.toContain(word);
    }
  });

  it('pins snake_case on the JSON side', () => {
    const me = spec.components.schemas.Me as { properties: Record<string, unknown> };
    for (const field of ['pack_credit', 'next_pack_in_seconds', 'showcase_title']) {
      expect(me.properties, field).toHaveProperty(field);
    }
    const hamster = spec.components.schemas.Hamster as { properties: Record<string, unknown> };
    expect(hamster.properties).toHaveProperty('image_url');
    expect(hamster.properties).toHaveProperty('source_url');
  });

  it('declares POST /me/packs/open with no request body', () => {
    const op = spec.paths['/me/packs/open']?.post as unknown as { requestBody?: unknown };
    expect(op.requestBody).toBeUndefined();
  });
});
