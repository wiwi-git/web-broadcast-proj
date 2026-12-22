# libwebrtc는 네이티브 코드에서 Java 클래스와 메서드를 이름으로 찾는다
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
# libwebrtc가 라이브러리를 읽어 들일 때(JNI_OnLoad) 찾는 클래스. 빠지면 릴리스에서만 라이브·방송을 여는 순간 죽는다
-keep class org.jni_zero.** { *; }
-dontwarn org.jni_zero.**
