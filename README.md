# update-v2 通道

应用内更新检测读取本分支的 `update.json`，备用路径是 `version.json`（内容相同）。

- 仓库：`ZYouXPro/Trackr`
- 当前版本：`0.2.1-zyoux`（versionCode 23）
- 只保留正式通道，beta 通道已移除

`update.json` 由 `.github/workflows/update-branch.yml` 在发布 tag 时自动覆盖，一般不需要手改。
