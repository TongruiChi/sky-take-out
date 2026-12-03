# 0002 用 Springdoc 生成接口文档

状态：迁移检查点采用，随 HTTP 及 OpenAPI 验收。

## 问题与备选

原版使用 Springfox Docket 和 Knife4j 的 Boot 2 集成。迁移 Jakarta 时，可以暂时移除文档功能、选 Boot 3 兼容的 Knife4j，或直接用 Springdoc。完全移除会使旧的调试入口消失；继续保留旧入门版本不适合作为跨版本方案。

## 决定与步骤

用 Springdoc 的 Boot 3 starter；Swagger 2 注解映射为 OpenAPI 3 注解。保留 `/doc.html` 作为 UI 入口，分别用 /admin/** 和 /user/** 定义接口分组。Web 配置改为 WebMvcConfigurer，保留原自定义 JSON converter 和 JWT 拦截路径；不靠调整鉴权来让文档测试通过。

## 验收与回退

编译后仍用同一组登录、401、分类分页、营业切换断言，并检查 `/v3/api-docs/admin` 与 `/v3/api-docs/user` 返回的路径。若调试入口或 JSON 行为不一致，先留证据，不把候选标为通过。未涉及数据库迁移，回退使用上个验收提交。

[Springdoc 兼容性矩阵](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot)。
