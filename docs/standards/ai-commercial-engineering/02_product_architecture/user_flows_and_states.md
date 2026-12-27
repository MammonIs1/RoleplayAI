# 用户流程、业务流程与状态模型

## 流程规格

每个核心流程至少描述：
- 入口
- 用户动作
- 系统处理
- 数据变化
- 可见反馈
- 成功终点
- 取消/返回
- 失败分支
- 重试与恢复
- 权限/网络/账号依赖

## 状态模型

不要只用“页面是否打开”描述状态。应识别业务对象状态、请求状态和 UI 状态。

常见请求状态：
`idle → loading → success | empty | error`

其他必须考虑的状态：
- refreshing
- pagination_loading
- offline
- permission_required
- permission_denied
- expired
- submitting
- submit_success
- submit_failed
- partial_success
- stale_data

## 状态一致性

- 状态来源必须明确，避免多个组件各自维护互相冲突的副本。
- 异步请求要处理过期响应和重复提交。
- 返回页面时决定恢复滚动位置、筛选条件和草稿。
- 失败后保留用户已输入的数据，除非有明确安全原因。
- 对不可逆操作提供确认、撤销或恢复策略。
