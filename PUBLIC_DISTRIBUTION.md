# 公开候选包边界（第一批：配置隔离）

本轮仅配置隔离，不是正式发布验收。不要直接压缩工作目录、克隆目录或 `.git`；本地历史仍有未清理的旧敏感对象，本轮不改写历史。

## 什么可以进入候选包

唯一入口为 `scripts/public-policy.json` 中列出的精确文件和受类型限制的源码目录。执行：

```powershell
python scripts/public_package.py --source-only
# 在完成下述公开构建后，加上二进制检查：
python scripts/public_package.py
```

输出只允许放在本开发副本的 `public-output` 下；目录存在时拒绝覆盖。候选输出含源码 ZIP、（如已构建）一个明确的二进制文件、SHA256 清单和检查结果。不是压缩整个目录，不带 `.git`，也不允许自行改用 `git archive HEAD` 作为已审发布物。

## 禁止发布

- 真实 `local.properties`、`.env*`、个人 AI 服务配置、API Key/Webhook。
- 数据库及 WAL/SHM/journal、Cookie、浏览器登录档案、简历和聊天/页面截图/XML、日志。
- keystore、密码、签名私钥、私有备份、Git bundle/历史、编译缓存。
- 根目录旧 APK/JAR、本机启动入口、诊断文档、机器缓存。
- 未审阅图片、二维码、个人捐赠/联系图片和扩展安装包。

已有合成测试 XML 和 Java 简历导入代码不属于个人简历；只有白名单路径可进入。源码允许路径也会扫描，不是单靠 `.gitignore`。以后新增文件不会当然可发布，应先审查再修改白名单。

`config/ai.example.json` 只是字段说明，不是自动导入器。主 Base URL 默认 `https://api.chatnest.top/v1`（肥鱼白饭店 API，作者运营、非必选）；备用示例用 `.invalid`。主、备用 Key 和模型均为空，用户自行选择，不默选未核实模型。

## 检查边界

工具扫描解包内容、敏感路径/凭据特征、SQLite 文件头；用 `--sentinels` 可提供仅含虚构值的 JSON 数组做负面检查，错误不输出配置值。JAR 依赖也递归检查虚构标记。输出包含 SHA256，但不是完整隐私审计，也不代表许可证/历史/兼容性已经通过。不能把真实密钥传给 `--sentinels`，更不能把检查报告当成公开 Git 历史许可。

本轮不启动服务/投递、不调用 AI、不安装手机、不变更启动脚本或数据库结构。

## 安卓公开构建与配置

- `app/build.gradle` 不读取任何 `ai.*` 本机构建字段，也不生成 `BuildConfig.AI_*`。
- 新安装的主地址为上述非强制默认值，已有地址（含主动留空）保留；主备用 Key、模型为空，备用地址为空。获取/测试/预览只使用当前表单，不触发整页保存。
- 不做供应商切换、不去除用户模型的 `Pro/` 或 `LoRA/` 前缀。
- `local.properties` 仅供 Android 工具读取 `sdk.dir`，绝不进入包内。
- 候选用 `:app:assembleRelease` 生成 `app/build/outputs/apk/release/app-release-unsigned.apk`，未签名、不安装、不发布。不需要个人签名文件。正式签名和升级版本号另行确认，本轮不改。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --no-daemon
python scripts/public_package.py
```

生成 unsigned 候选前应在新的终端确保未设置 `ANDROID_KEYSTORE_PATH` 等个人签名变量，勿删除或修改用户真实签名文件。

## 老用户升级方案（说明，不在任何真实手机上执行）

1. 用户自己明确保存到 SharedPreferences 的主、备用地址、模型、明文/加密 Key 不由配置初始化逻辑覆盖。已有加密存储机制保留。
2. 仅存在于旧 APK 常量、未真正保存的值无法由新 APK 读回；未保存的 Key/模型保持为空，缺失主地址显示非强制默认值；不扫描旧 APK 或猜测原服务，不静默提升备用通道，用户须核对地址与对应 Key。
3. 升级前，用户在旧版本核对自己的服务信息并安全保存；不能把作者旧内置 Key 作为迁移来源。升级后补齐缺失字段，检查主/备用顺序，再自行决定是否连接测试（会访问用户服务）。
4. 本轮不自动迁移、不导出用户秘密、不改你的手机。未来同签名升级需单独安排真机验收；不要求卸载或清数据。Android Keystore 换机/卸载失效不在本轮处理。
5. 配置回归测试使用内存 SharedPreferences，证明初始化不重写 AI 键。真机 Keystore 解密及安装升级未在本轮验证。
