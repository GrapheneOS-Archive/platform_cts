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
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;

/**
 * Processes {@code @AudioRTS} annotations to generate the static {@code RtsTestRegistry}.
 *
 * <p>Uses {@code @SupportedAnnotationTypes("*")} to force {@code javac} to invoke this processor
 * even on modules with zero {@code @AudioRTS} annotations (e.g. core framework libraries). This
 * guarantees that {@code RtsTestRegistry.java} is always generated during Round 1 of clean builds.
 */
@SupportedAnnotationTypes("*")
public class RtsTestProcessor extends AbstractProcessor {

    static final String ANNOTATION_AUDIO_RTS_FQCN =
            "com.android.cts.verifier.audio.rts.base.AudioRTS";
    static final String BASE_TEST_FQCN = "com.android.cts.verifier.audio.rts.base.RtsBaseTest";
    static final String CONTEXT_FQCN = "android.content.Context";
    static final String RTS_TEST_REGISTRY_FQCN =
            "com.android.cts.verifier.audio.rts.RtsTestRegistry";

    private final Set<String> mTestClasses = new LinkedHashSet<>();
    private final Set<Element> mOriginatingElements = new LinkedHashSet<>();
    private boolean mHasGenerated = false;

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (mHasGenerated) {
            return false;
        }

        for (TypeElement annotation : annotations) {
            if (annotation.getQualifiedName().contentEquals(ANNOTATION_AUDIO_RTS_FQCN)) {
                for (Element element : roundEnv.getElementsAnnotatedWith(annotation)) {
                    if (validateAnnotatedElement(element)) {
                        mOriginatingElements.add(element);
                        TypeElement typeElement = (TypeElement) element;
                        if (isAnnotationEnabled(typeElement, annotation)) {
                            mTestClasses.add(typeElement.getQualifiedName().toString());
                        }
                    }
                }
            }
        }

        generateRegistry();
        mHasGenerated = true;

        // Return false to avoid claiming non-AudioRTS annotations when using
        // @SupportedAnnotationTypes("*").
        return false;
    }

    /**
     * Validates that the annotated element satisfies the RTS test contract. Emits compile-time
     * diagnostic errors if invalid.
     */
    private boolean validateAnnotatedElement(Element element) {
        if (element.getKind() != ElementKind.CLASS) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Annotation @AudioRTS can only be applied to classes!",
                            element);
            return false;
        }

        TypeElement typeElement = (TypeElement) element;

        // 1. Reject abstract classes
        if (typeElement.getModifiers().contains(Modifier.ABSTRACT)) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Abstract class "
                                    + typeElement.getQualifiedName()
                                    + " cannot be annotated with @AudioRTS!",
                            element);
            return false;
        }

        // 2. Reject non-static nested classes
        if (typeElement.getNestingKind().isNested()
                && !typeElement.getModifiers().contains(Modifier.STATIC)) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Nested class "
                                    + typeElement.getQualifiedName()
                                    + " annotated with @AudioRTS must be static!",
                            element);
            return false;
        }

        // 3. Must extend RtsBaseTest
        TypeElement baseTestType = processingEnv.getElementUtils().getTypeElement(BASE_TEST_FQCN);
        if (baseTestType == null) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Cannot resolve base test class " + BASE_TEST_FQCN + " on classpath!",
                            element);
            return false;
        }
        TypeMirror baseTestMirror = baseTestType.asType();
        if (!processingEnv.getTypeUtils().isSubtype(typeElement.asType(), baseTestMirror)) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Class "
                                    + typeElement.getQualifiedName()
                                    + " annotated with @AudioRTS must extend RtsBaseTest!",
                            element);
            return false;
        }

        // 4. Must have a public constructor accepting Context (android.content.Context)
        if (!hasPublicContextConstructor(typeElement)) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Class "
                                    + typeElement.getQualifiedName()
                                    + " annotated with @AudioRTS must have a public constructor"
                                    + " accepting (android.content.Context)!",
                            element);
            return false;
        }

        return true;
    }

    private boolean hasPublicContextConstructor(TypeElement typeElement) {
        TypeElement contextType = processingEnv.getElementUtils().getTypeElement(CONTEXT_FQCN);
        TypeMirror contextMirror = (contextType != null) ? contextType.asType() : null;

        for (Element enclosed : typeElement.getEnclosedElements()) {
            if (enclosed.getKind() == ElementKind.CONSTRUCTOR) {
                ExecutableElement constructor = (ExecutableElement) enclosed;
                if (constructor.getModifiers().contains(Modifier.PUBLIC)) {
                    List<? extends VariableElement> params = constructor.getParameters();
                    if (params.size() == 1) {
                        TypeMirror paramType = params.get(0).asType();
                        if (contextMirror != null
                                && processingEnv
                                        .getTypeUtils()
                                        .isSameType(paramType, contextMirror)) {
                            return true;
                        }
                        if (paramType.toString().equals(CONTEXT_FQCN)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean isAnnotationEnabled(TypeElement element, TypeElement annotation) {
        for (AnnotationMirror mirror : element.getAnnotationMirrors()) {
            if (mirror.getAnnotationType().asElement().equals(annotation)) {
                for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> entry :
                        processingEnv
                                .getElementUtils()
                                .getElementValuesWithDefaults(mirror)
                                .entrySet()) {
                    if (entry.getKey().getSimpleName().contentEquals("enabled")) {
                        Object value = entry.getValue().getValue();
                        if (value instanceof Boolean) {
                            return (Boolean) value;
                        }
                    }
                }
            }
        }
        return true;
    }

    private boolean generateRegistry() {
        try {
            JavaFileObject builderFile =
                    processingEnv
                            .getFiler()
                            .createSourceFile(
                                    RTS_TEST_REGISTRY_FQCN,
                                    mOriginatingElements.toArray(new Element[0]));
            if (builderFile == null) {
                return false;
            }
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
                String registryFqcn = RTS_TEST_REGISTRY_FQCN;
                int lastDot = registryFqcn.lastIndexOf('.');
                String packageName = (lastDot != -1) ? registryFqcn.substring(0, lastDot) : "";
                String simpleClassName =
                        (lastDot != -1) ? registryFqcn.substring(lastDot + 1) : registryFqcn;

                if (!packageName.isEmpty()) {
                    writer.write("package " + packageName + ";\n\n");
                }
                writer.write("public final class " + simpleClassName + " {\n");
                writer.write("    private " + simpleClassName + "() {}\n");
                writer.write("    public static final String[] RTS_TESTS = new String[] {\n");
                List<String> sortedTests = new ArrayList<>(mTestClasses);
                Collections.sort(sortedTests);
                for (String test : sortedTests) {
                    writer.write("        \"" + test + "\",\n");
                }
                writer.write("    };\n");
                writer.write("}\n");
            }
            return true;
        } catch (IOException e) {
            processingEnv
                    .getMessager()
                    .printMessage(
                            Diagnostic.Kind.ERROR,
                            "Failed to generate RtsTestRegistry: " + e.getMessage());
            return false;
        }
    }
}
