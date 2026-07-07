/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.cts.verifier.audio.rts.processor;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;

@SupportedAnnotationTypes("com.android.cts.verifier.audio.rts.base.AudioRTS")
public class RtsTestProcessor extends AbstractProcessor {

    private final Set<String> testClasses = new LinkedHashSet<>();
    private final Set<Element> originatingElements = new LinkedHashSet<>();

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    private boolean mHasGenerated = false;

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (mHasGenerated || roundEnv.processingOver()) {
            return false;
        }

        boolean foundElements = false;
        for (TypeElement annotation : annotations) {
            for (Element element : roundEnv.getElementsAnnotatedWith(annotation)) {
                foundElements = true;
                if (element instanceof TypeElement) {
                    originatingElements.add(element);
                    boolean isEnabled = true;
                    for (AnnotationMirror mirror : element.getAnnotationMirrors()) {
                        if (mirror.getAnnotationType().asElement().equals(annotation)) {
                            for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue>
                                    entry :
                                            processingEnv
                                                    .getElementUtils()
                                                    .getElementValuesWithDefaults(mirror)
                                                    .entrySet()) {
                                if (entry.getKey().getSimpleName().contentEquals("enabled")) {
                                    Object value = entry.getValue().getValue();
                                    if (value instanceof Boolean) {
                                        isEnabled = (Boolean) value;
                                    }
                                }
                            }
                        }
                    }
                    if (isEnabled) {
                        testClasses.add(((TypeElement) element).getQualifiedName().toString());
                    }
                }
            }
        }

        if (foundElements) {
            generateRegistry();
            mHasGenerated = true;
        }

        return false;
    }

    private void generateRegistry() {
        try {
            JavaFileObject builderFile =
                    processingEnv
                            .getFiler()
                            .createSourceFile(
                                    "com.android.cts.verifier.audio.rts.RtsTestRegistry",
                                    originatingElements.toArray(new Element[0]));
            try (Writer writer = builderFile.openWriter()) {
                writer.write(
                        "/*\n"
                            + " * Copyright (C) 2026 The Android Open Source Project\n"
                            + " *\n"
                            + " * Licensed under the Apache License, Version 2.0 (the"
                            + " \"License\");\n"
                            + " * you may not use this file except in compliance with the"
                            + " License.\n"
                            + " * You may obtain a copy of the License at\n"
                            + " *\n"
                            + " *      http://www.apache.org/licenses/LICENSE-2.0\n"
                            + " *\n"
                            + " * Unless required by applicable law or agreed to in writing,"
                            + " software\n"
                            + " * distributed under the License is distributed on an \"AS IS\""
                            + " BASIS,\n"
                            + " * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or"
                            + " implied.\n"
                            + " * See the License for the specific language governing permissions"
                            + " and\n"
                            + " * limitations under the License.\n"
                            + " */\n\n");
                writer.write("package com.android.cts.verifier.audio.rts;\n\n");
                writer.write("public final class RtsTestRegistry {\n");
                writer.write("    private RtsTestRegistry() {}\n");
                writer.write("    public static final String[] RTS_TESTS = new String[] {\n");
                List<String> sortedTests = new ArrayList<>(testClasses);
                Collections.sort(sortedTests);
                for (String test : sortedTests) {
                    writer.write("        \"" + test + "\",\n");
                }
                writer.write("    };\n");
                writer.write("}\n");
            }
        } catch (IOException e) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Failed to generate RtsTestRegistry: " + e.getMessage());
        }
    }
}
