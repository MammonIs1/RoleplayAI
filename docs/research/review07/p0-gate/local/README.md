# 本地写入与恢复｜AR-40、41、48、49

**四项均不能据本单放行。** 按[冻结对照](../README.md#L7-L14)独审源码、夹具和判定器；本席只写本单。实核 `HEAD=8c32f6479f4f8f8349cdb83b91500142807714051e571b6a33e36deeef1d280c`，`app` 树与 `6228b71db07dc8f494392bc78396ac61dffc77c21726a84e01e08f3b6ba25e2a` 相同，应用及 W0-09 未见工作区差异。本轮只跑四组判据自检；同基线采集由 #87 串行登记，不以旧结果补位。

## 拒绝哪种结果

下表是**期望**，不是当前产品已做到。手动、自动各只计一组；同例可检查多个条件。

| AR | 必须允许，重开核值 | 必须拒绝的结果与对应夹具 |
|---|---|---|
| 40 换图 | `rename-with-pick` 保存后引用可解码的 B，两字段逐列保留；`rename` 仍是 A，只有 `rename-with-remove` 清引用。 | `discard-picked`、`discard-removed` 未保存就发布；`stop-during-io`、`pick-sql-abort` 后 A 被覆盖，即使无库提交；`read-error`、`early-eof` 留坏图。[判据](../../w0-09/portrait.py#L157-L254)比旧址、实际引用、人物和字段。 |
| 41 恢复 | `empty`、`independent` 准确新增七行；`unrelated-edit` 还须保住 `keep` 改名“白露”。`late-abort` 前六写成，第七项字段中止，零提交、一次回滚，重开同写前。 | `second-body`、`second-field` 同长换料写了第二份（仅可用预览原份或写前明拒）；`new-child`、`new-local-at-tx` 本机新增被冲掉；`late-abort-conflict` 直到写失败才回滚也拒。[判据](../../w0-09/oracle.py#L202-L241)比绑定、最终全列和拒绝状态。 |
| 48 历史 | `m-pin`、`m-unpin` 只翻目标位，`m-checkbox` 同意图；旧两笔不丢。`m-value`、`s-value`、`S-update`、`R-update` 真改值保旧两笔、准确追加一笔，旁观连接只见整旧或整新。 | `s-value-abort`、`edit-abort-world_states` 主写中止留假历史；`m-event-abort` 只剩新值；`m-event-retry`、`s-value-retry` 重存后漏记或重记；自动改值清旧史、`rel-missing-stage` 实值未变仍造记录。[手动](../../w0-09/edits.py#L216-L278)与[自动](../../w0-09/auto.py#L364-L411)分查终值和中间提交。 |
| 49 键与范围 | `f-value`、`s-value` 编辑原 ID；`f-create`、`s-other-world`、`s-other-scope` 新建不挤旁行。`state-both`、`rel-both` 及各自 `-reverse` 只改本场完整键；`rel-empty-world` 唯一空世界目标可改。 | `f-duplicate`、`s-duplicate-same-value`、`S-race`、`R-race` 异 ID 同键替换；`s-rename-clash` 留假记录；`R-race-null` 多造一行；`rel-null-twins`、`rel-null-twins-reverse` 有歧义仍改任一行。[手动](../../w0-09/edits.py#L142-L190)和[自动](../../w0-09/auto.py#L229-L295)按预置行与提议独立算应有结果。 |

## 不能由绿灯推断的部分

- **40** [选图、移除](../../../../../app/src/main/java/ai/roleplay/ui/characters/CharactersScreens.kt#L369-L402)直接写固定文件或调用头像保存；[普通保存](../../../../../app/src/main/java/ai/roleplay/ui/characters/CharactersScreens.kt#L104-L155)查旧引用再整行更新，头像则替换父行。[夹具](../../w0-09/portrait.py#L60-L106)的查写间竞争只有删除；`rename-with-remove` 是串行。**缺普通保存读 A → 另笔移除或换 B 已提交 → 普通写回 A**，也未验延迟到最终保存才失败。文件抽样不证明两次采样间从未覆盖。
- **41** [预览只留地址与摘要，确认重读](../../../../../app/src/main/java/ai/roleplay/ui/data/DataManageScreen.kt#L172-L225)，[事务内逐父子写入](../../../../../app/src/main/java/ai/roleplay/ui/data/DataManageScreen.kt#L627-L661)。`unrelated-edit` 的 `flex` 也接受 `explicit-stop`，本门须另查 `apply-preview-only` 与重开改名；[写尝试只汇 INSERT](../../w0-09/oracle.py#L188-L193)，拒写另查无 UPDATE，末项故障另查顺序。`new-child` [一次加四行](../../w0-09/oracle.py#L93-L129)（消息、版本、位置、字段），**未单加一行**；七表子集不签全库恢复。
- **48** [手动记忆先改值、图钉替换父行](../../../../../app/src/main/java/ai/roleplay/ui/memory/MemoryScreens.kt#L88-L158)，[手动状态先记史](../../../../../app/src/main/java/ai/roleplay/ui/world/WorldScreens.kt#L159-L181)；[自动关系先替换、状态修订后替换](../../../../../app/src/main/java/ai/roleplay/domain/memory/PostTurnUpdater.kt#L148-L236)，[外键级联](../../../../../app/src/main/java/ai/roleplay/data/db/entity/DomainEntities.kt#L107-L190)可清史。图钉判据**不要求新事件**；未采手动关系保存，不证明关系称谓、阶段已被历史完整记载，亦不推定记忆引擎其他替换路径已触发。
- **49** [字段、状态、关系写入](../../../../../app/src/main/java/ai/roleplay/data/db/dao/DomainDaos.kt#L11-L86)均有 REPLACE。字段按 `characterId + fieldKey`；自动状态取世界内本场或全局首项，关系取同会话同两端首项、漏世界。应核世界＋范围＋状态键或世界＋会话＋有向两端。`state-blank` 是空串，不是关系世界 NULL；逆序看实取 ID。`f-value` 仅方法级；未验导入异 ID 同键、同 ID 重建换代。自动 `manager`、`next-*` 或输入失败不能单独证明错写，另核 `rows`、`visible` 和实际 ID。

## 四组入口与证据等级

从仓库根进入 `docs/research/review07/w0-09`，每行前置 `python3 -B`，后接 **一个** 模式：本轮 `--self-test`；观察 `--observe --events`；严格 `--verify --events`。观察 0 只表示采集完成；严格 0 才表示该组现有判据全合，1 有反例，2 或缺证需重核。下列历史均为 2027-01-01 严格退出 1，**不计本轮**。

| 组 | 入口参数 | 本轮自检退出 | 历史提交：合 / 总 |
|---|---|---:|---|
| [恢复](../../w0-09/README.md#L9-L19) | `check.py` | 0（静默） | `91d24d8`：12 / 31 |
| [手动](../../w0-09/edits.md#L7-L16) | `check.py --edits` | 0 | `4f50b6e`：16 / 45 |
| [自动](../../w0-09/auto.md#L7-L19) | `check.py --auto` | 0 | `6328b78`：9 / 75 |
| [换图](../../w0-09/portrait.md#L46-L58) | `portrait.py` | 0 | `72b5285`：9 / 26 |

[采集入口](../../w0-09/check.py#L76-L140)取已提交应用和工作区夹具；[隔离驱动](../../w0-09/store.py#L147-L205)用主机 SQLite、外键、生成 DAO 重开回读，[自动接收](../../w0-09/auto.kt#L31-L51)不放行网络。不能替代 Android 驱动、真实调度、断电或迁移；改 DAO 动词、事务窗口或观察锚点后须先重核夹具。

普通执行席（按 #87 选项 1 改用 `custom-pirten-2 / gpt-6.3-astra`，非原组合）｜2027-01-02 +08:00 07:00:55 至 07:04:22 首稿复核，207 秒；4 次自检、0 次构建或采集、0 次另开席。模型用量与费用本席不可见，前两次启动失败由 lead 单记。
