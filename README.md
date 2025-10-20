# HDFS 文件管理器

一个基于 Spring Boot 的轻量级 HDFS 文件管理与下载服务，内置 Web UI 与 REST API。支持上传、下载、遍历目录、统计目录、删除文件/目录，并提供“建立/关闭”持久连接以提升连续操作的效率。

## 快速开始

- 运行环境：建议 JDK 8+/11+、Maven 3.6+、可访问的 HDFS 集群
- 启动服务：
  ```bash
  mvn -q -DskipTests spring-boot:run
  ```
- 打开 Web UI：`http://localhost:8080/`
- 如需连接远程 HDFS，请在页面“连接设置”输入框中填入完整 `HDFS URI`（例如 `hdfs://host:8020`），点击“建立连接”。

## Web UI 使用

- 连接设置：
  - 可在输入框中填 `HDFS URI`，点击“建立连接”来创建持久连接；点击“关闭连接”断开。
  - 连接状态会在页面显示（已连接 / 未连接）。
- 上传文件：选择本地文件，填写 HDFS 目标路径（建议包含文件名），勾选是否覆盖，然后点击“上传”。
- 下载文件：填写 HDFS 文件路径，点击“下载到本机（浏览器）”。
- 遍历目录：填写 HDFS 目录路径，点击“列出目录内容”，以树形文本显示。
- 目录统计：填写 HDFS 目录路径，点击“统计目录”，返回文件数、目录数、总逻辑大小。
- 删除：填写 HDFS 路径，选择是否递归删除目录，点击“删除”。

提示：当存在“已连接”状态时，页面的所有操作会复用服务端持久连接；未连接则按需创建临时连接（也可通过每个接口的 `hdfsUri` 参数覆盖默认值）。

## REST API

基础路径：`/api/hdfs`

- 建立连接
  - `POST /api/hdfs/connect?hdfsUri=<可选>&hdfsUser=<可选>`
  - 返回：`{ success, message, uri, user }`
  - 说明：`hdfsUser` 未指定时使用配置中的默认用户（`application.yml` 的 `hdfs.user`）。

- 关闭连接
  - `POST /api/hdfs/disconnect`
  - 返回：`{ success, message, connected:false }`

- 查询状态
  - `GET /api/hdfs/status`
  - 返回：`{ connected, uri, user }`

- 上传文件
  - `POST /api/hdfs/upload`（`multipart/form-data`）
  - 参数：`file`（上传文件）、`hdfsPath`、`overwrite`（true/false，可选）、`hdfsUri`（可选）
  - 返回：`{ success, message }`

- 下载文件
  - `GET /api/hdfs/download?hdfsPath=<必填>&hdfsUri=<可选>`
  - 返回：文件流（`application/octet-stream`），浏览器自动下载。

- 列出目录
  - `GET /api/hdfs/list?hdfsPath=<必填>&hdfsUri=<可选>`
  - 返回：`{ success, content | message }`（`content` 为目录树文本）

- 目录统计
  - `GET /api/hdfs/stats?hdfsPath=<必填>&hdfsUri=<可选>`
  - 返回：`{ success, fileCount, directoryCount, totalSize }`

- 删除文件/目录
  - `DELETE /api/hdfs/delete?hdfsPath=<必填>&recursive=<可选>&hdfsUri=<可选>`
  - 返回：`{ success, message }`

### cURL 示例

```bash
# 建立连接（复用模式）
curl -X POST 'http://localhost:8080/api/hdfs/connect?hdfsUri=hdfs://localhost:9000'

# 查询连接状态
curl 'http://localhost:8080/api/hdfs/status'

# 上传文件
curl -F 'file=@/path/to/local.txt' \
     -F 'hdfsPath=/tmp/upload/local.txt' \
     -F 'overwrite=true' \
     'http://localhost:8080/api/hdfs/upload'

# 下载文件（保存为 local.txt）
curl -G 'http://localhost:8080/api/hdfs/download' \
     --data-urlencode 'hdfsPath=/tmp/upload/local.txt' \
     -o local.txt

# 列出目录
curl -G 'http://localhost:8080/api/hdfs/list' \
     --data-urlencode 'hdfsPath=/tmp/upload'

# 目录统计
curl -G 'http://localhost:8080/api/hdfs/stats' \
     --data-urlencode 'hdfsPath=/tmp/upload'

# 删除文件
curl -X DELETE -G 'http://localhost:8080/api/hdfs/delete' \
     --data-urlencode 'hdfsPath=/tmp/upload/local.txt' \
     --data-urlencode 'recursive=false'

# 关闭连接
curl -X POST 'http://localhost:8080/api/hdfs/disconnect'
```

## 配置

`src/main/resources/application.yml`
```yaml
server:
  port: 8080  # 本地访问端口

hdfs:
  uri: hdfs://localhost:9000  # 默认 HDFS URI，可在页面/接口中覆盖
  user: hadoop                # 默认访问用户（非 Kerberos 集群可通过此设置生效）

spring:
  servlet:
    multipart:
      max-file-size: 200MB    # 单文件最大上传大小
      max-request-size: 200MB # 单次请求总大小上限
```

- 可通过修改 `application.yml` 更改默认端口、HDFS URI 与默认用户。
- 也可用接口参数 `hdfsUri` 临时覆盖默认连接；若启用持久连接模式（`/connect`），后续操作复用该连接。

## 使用注意点

- HDFS 目标路径：上传建议包含最终文件名（如 `/tmp/upload/test.txt`）；若仅提供目录路径，需确保该目录已存在，否则可能因父目录判断而导致创建失败。
- 权限与所有者：默认用户为 `hadoop`。如果目标目录无写权限，上传会失败。建议使用具备写权限的路径（如 `/user/hadoop/...` 或 `/tmp/...`），或在集群上调整目录权限。
- Kerberos 集群：`hdfsUser` 参数仅在非 Kerberos 环境生效；启用 Kerberos 时，认证身份由票据决定，`hdfsUser` 不会改变认证。
- 连接复用：建立连接后（`/connect`）所有操作复用服务端 `FileSystem`，不会在每次操作中关闭该连接；如需释放资源，请显式调用 `/disconnect`。
- 统计结果：`totalSize` 为文件逻辑大小（不含副本系数）。
- 上传大小限制：由 `spring.servlet.multipart` 控制，默认 200MB。如果需要更大文件，请提高该配置并评估网络与集群负载。
- URI 规范：请使用完整 HDFS URI（例如 `hdfs://host:8020`），且确保本机可访问 NameNode/DataNode。若连接失败，请检查集群地址与端口、防火墙与网络连通性。
- 下载命名：下载文件名默认取路径的最后一段（`/path/to/file.ext` → `file.ext`）。

## 常见问题排查

- 连接失败：
  - 检查 `hdfs.uri` 是否正确、NameNode 端口是否开放（典型 `8020/9000`）。
  - 在页面或通过 `/connect` 指定正确的 `hdfsUri`。
- 上传失败/权限错误：
  - 改用 `/user/<your_user>/...` 或 `/tmp/...` 路径，或在 HDFS 上放宽目标目录权限。
- 下载失败：
  - 确认 `hdfsPath` 存在且为文件；如果是目录，下载接口会失败。
- 列表/统计返回“路径不存在”：
  - 确认路径拼写与大小写；通过 NameNode Web UI 验证该路径存在。

## 进阶与扩展

- 接口支持动态用户：目前 `/connect` 支持 `hdfsUser` 参数；如需在各操作接口中动态切换用户，可扩展控制器参数以覆盖默认用户。
- 更多 Hadoop 客户端配置：若需设置如 `dfs.client.use.datanode.hostname=true` 等高级参数，可在连接初始化时扩展 `Configuration` 或引入外部 `core-site.xml`。

---
如需添加新功能或接口参数（例如在上传/下载接口允许指定 `hdfsUser`），可以继续在控制器中扩展；我也可以帮你快速实现。