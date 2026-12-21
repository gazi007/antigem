import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { canonicalizeJson } from "./signature-verifier.mjs";

const fixtureUrl = new URL("../../app/src/test/resources/execution/policy-canonical-json-v1.json", import.meta.url);
const vectors = JSON.parse(readFileSync(fixtureUrl, "utf8"));

for (const vector of vectors) {
  test(`policy canonical JSON v1: ${vector.name}`, () => {
    assert.equal(canonicalizeJson(JSON.parse(vector.inputJson)), vector.expected);
  });
}