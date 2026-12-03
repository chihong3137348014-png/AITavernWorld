# 星梦 Android

星梦是一个把 AI 对话、世界设定和剧情记录保存在本机的 Android 应用。公开源码对应星梦 **0.18.0**，Android 安装编号 **22**。

从上一份公开源码到这一版，图库增加了多级分类和人物专属图库，剧情配图可以按分类选择，聊天新增了提示词预算明细和提示词管理入口。

## 代码入口

- `app/src/main/java/com/aitavern/world/data` 包含数据库、导入和图库记录。
- `app/src/main/java/com/aitavern/world/domain/engine/gallery` 包含插图标记解析、段落定位和关键词匹配。
- `app/src/main/java/com/aitavern/world/presentation/ui` 包含 Android 界面。

这个仓库可用于浏览实现、讨论问题和提交代码修改。完整安装包还依赖本地的内置提示词、预设及与它们打包在一起的实现和资源，单独克隆此仓库目前无法构建完整 APK。

提交改动时请写明涉及的页面、可复现步骤和预期结果。图库、聊天或存档问题可用自行制作的测试数据说明。
