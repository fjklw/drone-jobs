# kotlinx.serialization: @Serializable 클래스의 직렬화기 유지 (라이브러리 기본 규칙으로 대부분 처리됨)
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class io.github.fjklw.jobs.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers @kotlinx.serialization.Serializable class io.github.fjklw.expo.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
