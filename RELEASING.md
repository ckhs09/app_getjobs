# 发布流程

## 版本号

同时修改 `app/build.gradle` 中的：

- `versionCode`
- `versionName`

并更新 `CHANGELOG.md`。

## 构建

```powershell
.\gradlew.bat clean :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

## 签名

Release 签名参数必须通过本机环境变量或 CI Secrets 提供，禁止提交 keystore 和密码。

建议变量：

- `ANDROID_KEYSTORE_PATH`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

在尚未配置签名时，可以继续发布 Debug APK 用于测试，但不建议作为正式稳定版本分发。

## GitHub Release

- 上传签名 APK。
- 附上 SHA256 校验值。
- 写明支持的 Android 和 BOSS 版本。
- 说明已知限制和页面兼容性风险。
- 确认发布物不包含个人数据。
