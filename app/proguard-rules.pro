# 海螺安卓客户端 R8 / ProGuard 规则（release 启用）

# WebView 原生桥接（W1/W2/W3）：WebMessageListener 回调与注入对象通过 WebView 框架触发。
# 保留桥接实现类及其内部匿名回调，避免 R8 重命名/裁剪后桥接失效。
-keep class io.github.tsjworldcode.hailuome.web.HailuoAppBridge { *; }
-keep class io.github.tsjworldcode.hailuome.web.HailuoAppBridge$* { *; }

# 若未来使用 @JavascriptInterface，保留被注解的方法
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
