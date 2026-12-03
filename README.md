# update 通道

应用内更新检测读取本分支的 `update.json`，备用路径是 `version.json`（内容相同）。

- 仓库：`ZYouXPro/Trackr`
- 当前版本：`0.8.8-zyoux`（versionCode 88）

`update.json` 由 `.github/workflows/update-branch.yml` 在发布 tag 时自动覆盖，一般不需要手改。
