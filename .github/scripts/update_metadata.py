#!/usr/bin/env python3
import os
import re
import json
import datetime
import subprocess

def main():
    tag = os.environ.get("TAG_NAME", "").strip()
    # 如果 tag 来自 ref，例如 refs/tags/v0.0.3，提取 tag 名
    if tag.startswith("refs/tags/"):
        tag = tag.replace("refs/tags/", "")

    release_body = os.environ.get("RELEASE_BODY", "").strip()

    # 版本名称：如果 tag 为形如 v0.0.3，则去掉前导 v
    version_name = tag.lstrip("v") if tag else "0.0.1"

    # 从 androidApp/build.gradle.kts 中解析 versionCode 与 versionName（若 tag 未指定）
    version_code = 1
    gradle_path = "androidApp/build.gradle.kts"
    if os.path.exists(gradle_path):
        with open(gradle_path, "r", encoding="utf-8") as f:
            content = f.read()
            match_code = re.search(r"versionCode\s*=\s*(\d+)", content)
            if match_code:
                version_code = int(match_code.group(1))
            if not tag:
                match_name = re.search(r'versionName\s*=\s*"([^"]+)"', content)
                if match_name:
                    version_name = match_name.group(1)

    # 提取 changelog
    changelog = release_body
    if not changelog:
        try:
            # 尝试获取最近一次提交信息作为 changelog 兜底
            commit_msg = subprocess.check_output(
                ["git", "log", "-1", "--pretty=format:%s\n%b"],
                text=True
            ).strip()
            changelog = commit_msg if commit_msg else f"发布版本 {tag or version_name}"
        except Exception:
            changelog = f"发布版本 {tag or version_name}"

    out_dir = os.environ.get("OUTPUT_DIR", "update-branch")
    out_json_path = os.path.join(out_dir, "update.json")

    publish_time = datetime.date.today().isoformat()

    # 应用内只做「检查更新」提示，不再下载安装，所以元数据只需要版本信息和更新日志。
    # 下载地址、ABI 分包、强制更新这些字段已经不再被 App 读取，不再生成。
    update_data = {
        "versionCode": version_code,
        "versionName": version_name,
        "changelog": changelog,
        "publishTime": publish_time
    }

    os.makedirs(out_dir, exist_ok=True)
    for filename in ["update.json", "version.json"]:
        target = os.path.join(out_dir, filename)
        with open(target, "w", encoding="utf-8") as f:
            json.dump(update_data, f, ensure_ascii=False, indent=2)
            f.write("\n")

    print(f"Successfully updated metadata in {out_dir}:")
    print(json.dumps(update_data, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
