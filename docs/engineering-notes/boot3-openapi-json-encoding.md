# Springdoc 返回 200 但正文不是 JSON 对象

## 复现

JDK 21 / Spring Boot 3.5.16 已通过编译和原 HTTP 回归。访问分组 OpenAPI JSON 时 HTTP 为 200，但 Python 解析后的值是字符串，随后访问 paths 失败。旧 MVC 配置把自定义 Jackson converter 插在所有 converter 之前。

## 取舍和修正

Springdoc 在这个入口返回已经编码的字节。把 Jackson 放在字节转换器之前，会让原始内容再进入一次 JSON 序列化。备选是按 URL 特判文件输出，或保留 Boot 的转换器顺序、只为其现有 Jackson converter 设置项目原有的 mapper。选择后者，保留原业务 JSON 定制和默认的字节处理，无额外路由特例。

## 验证和回退

同时回归业务端点和 OpenAPI 响应类型、分组路径；如果旧日期等 JSON 行为变动，回查基线后再决定。变更只涉及 MVC 配置和文档，无数据写入或 schema 迁移。本检查点仍不是生产发布。
