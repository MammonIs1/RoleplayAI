# 主技能：AI 商业级产品研发

## 何时使用

任何需要构建、重构、改版或完善真实软件产品的任务。包括 Android、iOS、Web、桌面端和跨平台应用。单纯修复一个明确的小 Bug 时，可按需读取相关模块，但仍遵守诚实验证规则。

## 工作模式

### A. 新产品模式
先读：
- `01_product_strategy/product_discovery.md`
- `02_product_architecture/information_architecture.md`
- `03_reference_research/reference_method.md`
- `04_art_direction/art_direction.md`
- `11_workflows/stage_gates.md`

### B. 既有项目模式
先读：
- `02_product_architecture/project_audit.md`
- `08_implementation/engineering_workflow.md`
- `10_agent_orchestration/agent_roles.md`
- `11_workflows/stage_gates.md`

### C. UI/UX 专项模式
先读：
- `04_art_direction/`
- `05_visual_design/`
- `06_ux_interaction/`
- `09_quality/visual_acceptance.md`
- `09_quality/interaction_acceptance.md`

### D. 性能/稳定性专项模式
先读：
- `08_implementation/performance.md`
- `09_quality/performance_acceptance.md`
- `09_quality/regression_testing.md`

## 标准工作顺序

1. 项目与需求审计
2. 产品定位和用户任务分析
3. 信息架构与业务流程
4. 参考产品取证与设计机会识别
5. 艺术指导与视觉方向冻结
6. 设计系统和页面规格
7. 交互模型与完整状态设计
8. 技术架构与实现计划
9. 分批开发和持续集成
10. 真实运行、视觉/交互/功能/性能测试
11. 独立质量审查
12. 修复、回归、交付

## 关键判断

- 设计语言是基础设施，不是审美本身。
- 组件一致性不能替代页面构图与内容层级。
- 页面数量不能代表产品完整度。
- 可点击不能代表交互正确。
- API 接通不能代表业务流程正确。
- 编译通过不能代表运行稳定。
- 截图相似不能代表用户体验优秀。
- 自动化测试通过不能代表产品无缺陷。
- 模型自评不能替代独立验收。

## 每轮工作结束时必须输出

1. 本轮完成了什么。
2. 修改了哪些文件/模块。
3. 哪些测试实际运行及其结果。
4. 哪些验证没有执行及原因。
5. 当前阻塞和风险。
6. 下一步最有价值的工作。
