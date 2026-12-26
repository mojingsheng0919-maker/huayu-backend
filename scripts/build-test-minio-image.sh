#!/usr/bin/env bash
# 构建与测试同版本的 MinIO 测试镜像：固定版本 + 固定 SHA-256，避免 Docker Hub 仓库漂移。
set -euo pipefail

version="RELEASE.2025-04-22T22-12-26Z"
expected_sha="53e2a2cb16c5366ea6fbbc479c19ddb4c6a0948273e752f740fb1fbf27bb817c"
url="https://github.com/mojingsheng0919-maker/huayu-backend/releases/download/test-minio-${version}/minio-linux-amd64"
image="minio/minio:${version}"
repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
work_dir="$(mktemp -d)"
trap 'rm -rf "$work_dir"' EXIT

if command -v curl >/dev/null 2>&1; then
  curl --fail --location --retry 3 --retry-delay 2 --max-time 300 \
    --output "$work_dir/minio" "$url"
elif command -v wget >/dev/null 2>&1; then
  wget --tries=3 --timeout=60 -O "$work_dir/minio" "$url"
else
  echo "curl or wget is required" >&2
  exit 1
fi

echo "${expected_sha}  ${work_dir}/minio" | sha256sum --check -
cp "$repo_root/docker/minio-test.Dockerfile" "$work_dir/Dockerfile"
docker build --tag "$image" "$work_dir"
docker image inspect "$image" --format '{{.RepoTags}} {{.Id}}' >/dev/null
echo "Built verified test image $image"
