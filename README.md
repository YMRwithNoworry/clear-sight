# Clear Sight

Clear Sight 是一个 Minecraft 1.20.1 Forge 客户端模组。它仅为视线无遮挡的敌对生物和其他玩家，在实际场景深度遮挡测试通过后绘制贴合模型屏幕轮廓的金色渐变柔光，不会给模型内部整片染色。

## 环境要求

- Minecraft 1.20.1
- Minecraft Forge 47.x
- Java 17

模组只运行于客户端，可连接未安装本模组的 Forge 服务器。

## 构建

```powershell
.\gradlew.bat build
```

模组文件生成于 `build\libs\clear_sight-1.0.0.jar`。运行 `.\gradlew.bat runClient` 可以启动开发客户端。

## 设置

在主菜单 Mods 页面打开 Clear Sight 设置，可以切换敌对生物和其他玩家轮廓，调整红、绿、蓝、透明度、最大显示距离、柔光半径和亮度。也可以修改 `config\clear_sight-client.toml`。设置会即时应用。默认光晕半径为 12 屏幕像素，亮度为 100%。

开启玩家轮廓后，记分板没有队伍或只有一个队伍时，所有可见的其他玩家都会显示光晕。记分板有两个或更多队伍时，隐藏同队玩家的光晕，其他队伍和未入队的玩家仍会显示。空队伍也计入队伍总数。敌对生物使用 Minecraft 的生物分类判断。
