import { access, readdir, stat, statfs } from "node:fs/promises";
import { constants } from "node:fs";
import { resolve } from "node:path";

const ROOT = "/mnt/termux300/termux";
const HOME = resolve(ROOT, "home");
const BACKUP_DIRS = [
  ".local/backups",
  "LinuxShared/proot-distro/backups",
  "Projects/WormGPT-Android/backups",
];

async function exists(path) {
  try { await access(path, constants.F_OK); return true; }
  catch { return false; }
}

async function backupInventory(path) {
  if (!(await exists(path))) return { path, present: false, entries: 0, files: 0, directories: 0, immediate_file_bytes: 0 };
  const entries = await readdir(path, { withFileTypes: true });
  let files = 0, directories = 0, immediateFileBytes = 0;
  for (const entry of entries) {
    if (entry.isFile()) {
      files += 1;
      try { immediateFileBytes += (await stat(resolve(path, entry.name))).size; } catch {}
    } else if (entry.isDirectory()) directories += 1;
  }
  return { path, present: true, entries: entries.length, files, directories, immediate_file_bytes: immediateFileBytes };
}

export async function getStorageHealth({ root = ROOT, home = HOME } = {}) {
  const fs = await statfs(root);
  const blockSize = Number(fs.bsize);
  const totalBytes = Number(fs.blocks) * blockSize;
  const freeBytes = Number(fs.bfree) * blockSize;
  const availableBytes = Number(fs.bavail) * blockSize;
  const usedPercent = totalBytes > 0 ? Math.round(((totalBytes - freeBytes) / totalBytes) * 100) : 0;
  const status = usedPercent >= 95 ? "critical" : usedPercent >= 90 ? "warning" : "healthy";
  const backups = await Promise.all(BACKUP_DIRS.map(path => backupInventory(resolve(home, path))));
  return {
    schema_version: 1,
    mode: "read_only_storage_health",
    filesystem: {
      path: root, total_bytes: totalBytes, free_bytes: freeBytes,
      available_bytes: availableBytes, used_percent: usedPercent, status,
    },
    backups,
    safeguards: {
      reads_backup_contents: false,
      creates_or_deletes_backups: false,
      changes_mounts_or_permissions: false,
    },
  };
}
