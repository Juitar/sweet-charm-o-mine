# 发版验证

在项目根目录用 PowerShell 执行以下命令。脚本逐组启动独立的 Forge GameTest 世界，任一组失败都会停止打包。

```powershell
.\gradle\release-check.ps1 -Version 1.2.0-beta.2
```

省略 `-Version` 时使用 `gradle.properties` 中的版本。已缓存全部依赖时可加 `-Offline`。生成的重混淆 JAR 在 `build/libs` 下。

| 运行组合 | GWR | GWRE | BOMD |
| --- | --- | --- | --- |
| minimum | 2.4.0 | 无 | 无 |
| public | 2.6.1 | 公开版 1.2.9 | 无 |
| publicBomd | 2.6.1 | 公开版 1.2.9 | 有 |
| dev | 2.6.1 | 本地开发包 | 无 |
| devBomd | 2.6.1 | 本地开发包 | 有 |

默认验证前三组。需要一起验证相邻 GWRE 仓库时加 `-IncludeDev`，脚本会在公开版含 BOMD 的最终测试前额外运行 `devBomd`。本地包默认取自 `../GWR_expansions/build/libs/gwrexpansions-1.2.9.jar`。

单独复测可运行 `./gradlew runGameTestServer -Pcompat=publicBomd`。默认组合为 `public`。开发组合可以通过 `-PgwreLibs` 和 `-PgwreVersion` 指定本地目录和版本。普通 `build` 只编译测试，不启动测试服务器。

更新公开依赖时，在 `build.gradle` 一起更新 CurseForge 文件 ID 和原始 JAR 的 SHA-256。测试任务会在启动前检查校验值，进入世界后还会检查预期模组是否加载。

可选模组缺席时，相关 GameTest 会提前结束。发布前还应使用最终 JAR 验证真实客户端、多人操作与旧存档升级。
