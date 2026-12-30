// Starts Java from a small app of its own. macOS tells sounds apart by app, and every plain `java` counts as the same one.
// Takes Java's own arguments. The Java home folder comes in PRIMORDIA_JAVA, because Java calls main a second time on macOS.
// macOS opens it, and always in the folder "/" with its words going nowhere, so it goes to PRIMORDIA_FOLDER and writes to PRIMORDIA_OUT itself.
#include <dlfcn.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
typedef int (*Launch)(int, char **, int, const char **, int, const char **, const char *, const char *, const char *, const char *, unsigned char, unsigned char, unsigned char, int);
int main(int n, char **a) {
    char lib[4096]; const char *home = getenv("PRIMORDIA_JAVA");
    if (!home || snprintf(lib, sizeof lib, "%s/lib/libjli.dylib", home) >= (int)sizeof lib) { fprintf(stderr, "PRIMORDIA_JAVA is missing\n"); return 64; }
    const char *folder = getenv("PRIMORDIA_FOLDER"), *out = getenv("PRIMORDIA_OUT");
    if (out) { int f = open(out, O_WRONLY | O_CREAT | O_APPEND, 0644); if (f >= 0) { dup2(f, 1); dup2(f, 2); if (f > 2) close(f); } }
    if (folder && chdir(folder)) { perror(folder); return 66; }
    void *h = dlopen(lib, RTLD_NOW | RTLD_GLOBAL);
    Launch go = h ? (Launch)dlsym(h, "JLI_Launch") : NULL;
    if (!go) { fprintf(stderr, "%s\n", dlerror()); return 65; }
    return go(n, a, 0, NULL, 0, NULL, "21", "21", "java", "openjdk", 0, 1, 0, 0);
}
