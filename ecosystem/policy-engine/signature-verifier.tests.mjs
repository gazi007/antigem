import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { canonicalizeJson } from "./signature-verifier.mjs";

const fixtureUrl = new URL("../../app/src/test/resources/execution/policy-canonical-json-v1.json", import.meta.url);
const vectors = JSON.parse(readFileSync(fixtureUrl, "utf8"));

for (const vector of vectors) {
  test(`policy canonical JSON v1: ${vector.name}`, () => {
    assert.equal(canonicalizeJson(JSON.parse(vector.inputJson)), vector.expected);
  });
}
const requestFixtureUrl = new URL("../../app/src/test/resources/execution/execution-request-v1.json", import.meta.url);
const requestFixture = JSON.parse(readFileSync(requestFixtureUrl, "utf8"));

test("execution request v1 canonical bytes and SHA-256 match the shared fixture", () => {
  const request = JSON.parse(requestFixture.requestJson);
  const canonical = canonicalizeJson(request);
  assert.equal(canonical, requestFixture.canonicalJson);
  assert.equal(createHash("sha256").update(canonical, "utf8").digest("hex"), requestFixture.sha256);
  assert.equal(
    createHash("sha256").update(canonicalizeJson(request.payload), "utf8").digest("hex"),
    request.inputDigest
  );
});