// Starts Java from a small app of its own. macOS tells sounds apart by app, and every plain `java` counts as the same one.
// Takes Java's own arguments. The Java home folder comes in PRIMORDIA_JAVA, because Java calls main a second time on macOS.
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
typedef int (*Launch)(int, char **, int, const char **, int, const char **, const char *, const char *, const char *, const char *, unsigned char, unsigned char, unsigned char, int);
int main(int n, char **a) {
    char lib[4096]; const char *home = getenv("PRIMORDIA_JAVA");
    if (!home || snprintf(lib, sizeof lib, "%s/lib/libjli.dylib", home) >= (int)sizeof lib) { fprintf(stderr, "PRIMORDIA_JAVA is missing\n"); return 64; }
    void *h = dlopen(lib, RTLD_NOW | RTLD_GLOBAL);
    Launch go = h ? (Launch)dlsym(h, "JLI_Launch") : NULL;
    if (!go) { fprintf(stderr, "%s\n", dlerror()); return 65; }
    return go(n, a, 0, NULL, 0, NULL, "21", "21", "java", "openjdk", 0, 1, 0, 0);
}
