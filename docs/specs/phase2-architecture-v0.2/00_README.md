# RoleplayAI 第二阶段交付包

本包包含产品规格、竞品研究、目标架构和实施路线图。

## 文档清单

- `02_RESEARCH_AND_BENCHMARK.md`：竞品能力基准与关键机制拆解。
- `03_PRODUCT_SPECIFICATION.md`：产品定位、场景、核心概念、功能规格和优先级。
- `04_TARGET_ARCHITECTURE.md`：分层架构、现有代码映射、Model Gateway、Context Engine、Agent Runtime、数据模型和迁移策略。
- `05_IMPLEMENTATION_ROADMAP.md`：P0 风险、阶段顺序、端到端验收场景和测试矩阵。

## 关键约束

1. RoleplayAI 是通用 AI 客户端与智能体工作平台，不是 RP 专用软件。
2. 不推倒现有 Kotlin/Compose/Room 项目；以增量迁移为原则。
3. 文档中的目标架构和路线图不是已实现功能。
4. 源码事实、文档声明、竞品研究和设计推断应分开。
5. 功能状态不得只用“完成”表示，必须区分实现、接线、单测和真机验证。

## 当前基线

本轮基于 `roleplayai-source-20261227.zip` 静态读取。Room schema 当前为 v12；源码包包含 104 个 Kotlin 文件；测试源码中有 16 个 `*Test.kt` 文件。这里的文件数不等于测试用例数，亦不代表本轮已运行测试。

构建环境记录属于用户提供的既有记录；本轮没有成功独立构建，因为当前运行环境 Gradle 镜像域名解析失败。
