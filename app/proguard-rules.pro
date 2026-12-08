# Release builds: R8 removes informational log lines, which can name the app you read in or a note's folder.
# Warnings and errors stay, so problems can still be diagnosed; they must never contain note text (see CONTRIBUTING).
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
