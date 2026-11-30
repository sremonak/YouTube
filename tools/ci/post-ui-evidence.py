#!/usr/bin/env python3
"""Return exact PNG evidence through GitHub, splitting large gradients without lossy resizing."""
import argparse
import base64
import gzip
import hashlib
import json
import os
import pathlib
import subprocess
import time

p = argparse.ArgumentParser()
p.add_argument("directory", type=pathlib.Path)
p.add_argument("--run-id", required=True, type=int)
args = p.parse_args()
repo = os.environ["GITHUB_REPOSITORY"]
images = sorted(args.directory.rglob("*.png"))
if not args.directory.is_dir() or not images:
    raise ValueError(f"No PNG evidence found: {args.directory}")
for image in images:
    raw = image.read_bytes()
    if len(raw) > 4 * 1024 * 1024:
        raise ValueError(f"Evidence image too large: {image.name}")
    payload = json.dumps({"name": image.name, "png_base64": base64.b64encode(raw).decode()})
    encoded = base64.b64encode(gzip.compress(payload.encode())).decode()
    if len(encoded) <= 50000:
        bodies = ["VIDORA_UI_CANDIDATE\n" + encoded]
    else:
        pieces = [encoded[i:i + 30000] for i in range(0, len(encoded), 30000)]
        if len(pieces) > 20:
            raise ValueError(f"Too many evidence chunks: {image.name}")
        sha = hashlib.sha256(encoded.encode()).hexdigest()
        bodies = ["VIDORA_UI_CANDIDATE_CHUNK\n" + json.dumps({
            "run_id": args.run_id, "name": image.name, "sha256": sha,
            "index": i, "total": len(pieces), "data": piece,
        }) for i, piece in enumerate(pieces)]
    for index, body in enumerate(bodies):
        result = subprocess.run(["gh", "api", "--method", "POST", f"repos/{repo}/issues/1/comments", "--input", "-", "--jq", ".html_url"],
                                input=json.dumps({"body": body}), text=True, check=True, capture_output=True)
        print(image.name, index + 1, "/", len(bodies), result.stdout.strip(), flush=True)
        time.sleep(1)
