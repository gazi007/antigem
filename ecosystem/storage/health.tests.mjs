import test from "node:test";
import assert from "node:assert/strict";
import { mkdtemp, mkdir, rm, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { getStorageHealth } from "./health.mjs";

test("storage health reports filesystem metrics and never mutates backup data", async () => {
  const root = await mkdtemp(join(process.cwd(), ".test-storage-"));
  const home = join(root, "home");
  try {
    await mkdir(join(home, ".local/backups"), { recursive: true });
    await writeFile(join(home, ".local/backups/snapshot.info"), "metadata-only");
    const result = await getStorageHealth({ root, home });
    assert.ok(result.filesystem.total_bytes > 0);
    assert.ok(result.filesystem.available_bytes >= 0);
    assert.equal(result.backups[0].files, 1);
    assert.equal(result.safeguards.reads_backup_contents, false);
    assert.equal(result.safeguards.creates_or_deletes_backups, false);
  } finally { await rm(root, { recursive: true, force: true }); }
});

test("missing backup locations are reported without being created", async () => {
  const root = await mkdtemp(join(process.cwd(), ".test-storage-empty-"));
  try {
    const result = await getStorageHealth({ root, home: join(root, "missing-home") });
    assert.ok(result.backups.every(item => item.present === false));
  } finally { await rm(root, { recursive: true, force: true }); }
});
