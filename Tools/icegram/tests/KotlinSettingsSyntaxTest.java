import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles;
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment;
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer;
import org.jetbrains.kotlin.com.intellij.psi.PsiErrorElement;
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.kotlin.config.CompilerConfiguration;
import org.jetbrains.kotlin.psi.KtPsiFactory;

public final class KotlinSettingsSyntaxTest {
    public static void main(String[] args) throws Exception {
        var disposable = Disposer.newDisposable();
        try {
            var environment = KotlinCoreEnvironment.createForProduction(disposable, new CompilerConfiguration(), EnvironmentConfigFiles.JVM_CONFIG_FILES);
            var factory = new KtPsiFactory(environment.getProject(), false);
            for (String name : args) {
                var file = factory.createFile(Path.of(name).getFileName().toString(), Files.readString(Path.of(name)));
                var errors = PsiTreeUtil.collectElementsOfType(file, PsiErrorElement.class);
                if (!errors.isEmpty()) throw new AssertionError(name + ": " + errors);
            }
            System.out.println("PASS: Kotlin compiler PSI syntax for " + args.length + " settings sources (not Android type checking)");
        } finally { Disposer.dispose(disposable); }
    }
}
