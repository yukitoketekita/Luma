---
name: luma-settings
description: Apply when editing Luma Android settings, navigation or responsive layout.
---

先读 DESIGN.md 和 MainActivity.kt，核对主题、系统栏、语言和现有状态。修改前确认实际可用窗口宽度，复用 LayoutSpec 和现有控件。避免引入新 UI 框架。
运行 gradle :app:assembleDebug，在一次性 API 35 模拟器运行 bash tests/layout-review.sh（会改模拟器显示配置）。打开 layouts 中全部截图并核对 XML，检查主操作、空位对齐、遮挡、换行和导航。再切换四页、弹窗、中英日、明暗主题和横竖屏。修复后重新构建、截图和核验，列明未实测的部分。保持发布签名和版本不变，除非明确要求发布。
