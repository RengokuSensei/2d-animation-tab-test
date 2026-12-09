#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
MANIFEST="$REPO_ROOT/UPSTREAM_REFERENCES.json"
REFS_DIR="/mnt/adi/mega project/07_reference_footage_organized/android_editor_references"

PULL_REFS=false
if [[ "${1:-}" == "--pull" ]]; then
  PULL_REFS=true
fi

mkdir -p "$REFS_DIR"

echo "========================================================================"
echo " FrameForge Upstream Sync Checker"
echo " Manifest: $MANIFEST"
echo " Local Clones: $REFS_DIR"
echo "========================================================================"

python3 - "$MANIFEST" "$REFS_DIR" "$PULL_REFS" <<'PY'
import json
import os
import re
import subprocess
import sys

manifest_path, refs_dir, pull_flag = sys.argv[1], sys.argv[2], sys.argv[3] == "true"

with open(manifest_path, "r", encoding="utf-8") as f:
    data = json.load(f)

KEYWORDS = re.compile(
    r"(fix|crash|anr|oom|leak|stabl|perf|sync|seek|export|codec|vulkan|gl|"
    r"thermal|buffer|audio|trim|keyframe|memory|tombstone|scrub|proxy|effect)",
    re.IGNORECASE,
)

for repo in data["upstream_repos"]:
    name = repo["name"]
    url = repo["url"]
    branch = repo["branch"]
    pinned = repo["pinned_sha"]
    local_dir = os.path.join(refs_dir, name)

    print(f"\n>>> [{name}] ({url})")
    print(f"    Branch: {branch} | Pinned SHA: {pinned[:10]} ({repo['pinned_date']})")

    if not os.path.isdir(os.path.join(local_dir, ".git")):
        print(f"    Missing local clone — cloning into {local_dir}...")
        subprocess.run(["git", "clone", url, local_dir], check=True)

    subprocess.run(["git", "-C", local_dir, "fetch", "--all", "--tags", "--prune", "--quiet"], check=True)

    remote_ref = f"origin/{branch}"
    remote_sha = subprocess.check_output(
        ["git", "-C", local_dir, "rev-parse", remote_ref], text=True
    ).strip()

    if remote_sha == pinned:
        print(f"    Status: UP TO DATE ({remote_sha[:10]})")
        continue

    commits = subprocess.check_output(
        ["git", "-C", local_dir, "log", f"{pinned}..{remote_ref}", "--oneline", "--date=short", "--pretty=format:%h %ad %s"],
        text=True,
    ).strip().splitlines()

    print(f"    Status: {len(commits)} NEW COMMIT(S) upstream ({pinned[:10]} -> {remote_sha[:10]})")
    stability_hits = [c for c in commits if KEYWORDS.search(c)]
    print(f"    Stability/Core matches: {len(stability_hits)}")
    for line in commits[:25]:
        tag = "[CORE/FIX]" if KEYWORDS.search(line) else "[OTHER]   "
        print(f"      {tag} {line}")
    if len(commits) > 25:
        print(f"      ... ({len(commits) - 25} more; run git -C \"{local_dir}\" log {pinned[:10]}..{remote_ref} --oneline)")

    if pull_flag:
        print(f"    Fast-forwarding {local_dir} to {remote_ref}...")
        subprocess.run(["git", "-C", local_dir, "checkout", branch, "--quiet"], check=True)
        subprocess.run(["git", "-C", local_dir, "merge", "--ff-only", remote_ref], check=True)

print("\nDone. After porting improvements, update pinned_sha in UPSTREAM_REFERENCES.json.")
PY
