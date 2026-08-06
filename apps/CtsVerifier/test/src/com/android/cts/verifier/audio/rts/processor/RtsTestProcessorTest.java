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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.processing.Filer;
import javax.annotation.processing.Messager;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.Name;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;

@RunWith(JUnit4.class)
public class RtsTestProcessorTest {

    private static final String BASE_TEST_FQCN = RtsTestProcessor.BASE_TEST_FQCN;
    private static final String CONTEXT_FQCN = RtsTestProcessor.CONTEXT_FQCN;
    private static final String RTS_TEST_REGISTRY_FQCN = RtsTestProcessor.RTS_TEST_REGISTRY_FQCN;
    private static final String ANNOTATION_AUDIO_RTS_FQCN =
            RtsTestProcessor.ANNOTATION_AUDIO_RTS_FQCN;

    private RtsTestProcessor mProcessor;
    private ProcessingEnvironment mMockProcessingEnv;
    private Messager mMockMessager;
    private Elements mMockElements;
    private Types mMockTypes;
    private Filer mMockFiler;
    private RoundEnvironment mMockRoundEnv;
    private TypeElement mMockAnnotation;

    @Before
    public void setUp() {
        mProcessor = new RtsTestProcessor();
        mMockProcessingEnv = mock(ProcessingEnvironment.class);
        mMockMessager = mock(Messager.class);
        mMockElements = mock(Elements.class);
        mMockTypes = mock(Types.class);
        mMockFiler = mock(Filer.class);
        mMockRoundEnv = mock(RoundEnvironment.class);
        mMockAnnotation = mock(TypeElement.class);
        Name annotationName = mock(Name.class);
        when(annotationName.contentEquals(any())).thenReturn(true);
        when(annotationName.toString()).thenReturn(ANNOTATION_AUDIO_RTS_FQCN);
        when(mMockAnnotation.getQualifiedName()).thenReturn(annotationName);

        when(mMockProcessingEnv.getMessager()).thenReturn(mMockMessager);
        when(mMockProcessingEnv.getElementUtils()).thenReturn(mMockElements);
        when(mMockProcessingEnv.getTypeUtils()).thenReturn(mMockTypes);
        when(mMockProcessingEnv.getFiler()).thenReturn(mMockFiler);

        mProcessor.init(mMockProcessingEnv);
    }

    @Test
    public void testSupportedSourceVersion() {
        SourceVersion version = mProcessor.getSupportedSourceVersion();
        assertNotNull(version);
    }

    @Test
    public void testProcess_processingOver_returnsFalse() {
        when(mMockRoundEnv.processingOver()).thenReturn(true);
        boolean result = mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);
        assertFalse(result);
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_nonClassElement_logsError() {
        Element nonClass = mock(Element.class);
        when(nonClass.getKind()).thenReturn(ElementKind.INTERFACE);
        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(nonClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        verify(mMockMessager)
                .printMessage(
                        eq(Diagnostic.Kind.ERROR),
                        contains("Annotation @AudioRTS can only be applied to classes!"),
                        eq(nonClass));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_abstractClass_logsError() {
        TypeElement abstractClass =
                createMockTestClass(
                        "com.example.AbstractTest",
                        ElementKind.CLASS,
                        NestingKind.TOP_LEVEL,
                        EnumSet.of(Modifier.PUBLIC, Modifier.ABSTRACT),
                        true,
                        true,
                        true);

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(abstractClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        verify(mMockMessager)
                .printMessage(
                        eq(Diagnostic.Kind.ERROR),
                        contains("cannot be annotated with @AudioRTS!"),
                        eq(abstractClass));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_notSubtypeOfRtsBaseTest_logsError() {
        TypeElement testClass =
                createMockTestClass(
                        "com.example.NotSubtypeTest",
                        ElementKind.CLASS,
                        NestingKind.TOP_LEVEL,
                        EnumSet.of(Modifier.PUBLIC),
                        false,
                        true,
                        true);

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(testClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        verify(mMockMessager)
                .printMessage(
                        eq(Diagnostic.Kind.ERROR),
                        contains("must extend RtsBaseTest!"),
                        eq(testClass));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_missingContextConstructor_logsError() {
        TypeElement testClass =
                createMockTestClass(
                        "com.example.NoContextConstructorTest",
                        ElementKind.CLASS,
                        NestingKind.TOP_LEVEL,
                        EnumSet.of(Modifier.PUBLIC),
                        true,
                        false,
                        true);

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(testClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        verify(mMockMessager)
                .printMessage(
                        eq(Diagnostic.Kind.ERROR),
                        contains(
                                "must have a public constructor accepting"
                                        + " (android.content.Context)!"),
                        eq(testClass));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_validTestClass_generatesRegistry() throws Exception {
        TypeElement validClass = createValidMockClass("com.example.ValidSampleTest");

        JavaFileObject mockFileObject = mock(JavaFileObject.class);
        StringWriter writer = new StringWriter();
        when(mockFileObject.openWriter()).thenReturn(writer);
        when(mMockFiler.createSourceFile(eq(RTS_TEST_REGISTRY_FQCN), any()))
                .thenReturn(mockFileObject);

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(validClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        String generatedCode = writer.toString();
        assertTrue(generatedCode.contains("package com.android.cts.verifier.audio.rts;"));
        assertTrue(generatedCode.contains("public final class RtsTestRegistry"));
        assertTrue(generatedCode.contains("\"com.example.ValidSampleTest\","));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_filerIOException_logsError() throws Exception {
        TypeElement validClass = createValidMockClass("com.example.ValidSampleTest");

        when(mMockFiler.createSourceFile(eq(RTS_TEST_REGISTRY_FQCN), any()))
                .thenThrow(new IOException("Disk full"));

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(validClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        verify(mMockMessager)
                .printMessage(
                        eq(Diagnostic.Kind.ERROR),
                        contains("Failed to generate RtsTestRegistry: Disk full"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_nonStaticNestedClass_logsError() {
        TypeElement nestedClass =
                createMockTestClass(
                        "com.example.Outer$InnerTest",
                        ElementKind.CLASS,
                        NestingKind.MEMBER,
                        EnumSet.of(Modifier.PUBLIC),
                        true,
                        true,
                        true);

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(nestedClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        verify(mMockMessager)
                .printMessage(
                        eq(Diagnostic.Kind.ERROR), contains("must be static!"), eq(nestedClass));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_cannotResolveBaseTest_logsError() {
        TypeElement testClass =
                createMockTestClass(
                        "com.example.SampleTest",
                        ElementKind.CLASS,
                        NestingKind.TOP_LEVEL,
                        EnumSet.of(Modifier.PUBLIC),
                        false,
                        true,
                        true);
        when(mMockElements.getTypeElement(BASE_TEST_FQCN)).thenReturn(null);

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(testClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        verify(mMockMessager)
                .printMessage(
                        eq(Diagnostic.Kind.ERROR),
                        contains("Cannot resolve base test class"),
                        eq(testClass));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void testProcess_disabledAnnotation_skipsRegistry() throws Exception {
        TypeElement disabledClass =
                createMockTestClass(
                        "com.example.DisabledTest",
                        ElementKind.CLASS,
                        NestingKind.TOP_LEVEL,
                        EnumSet.of(Modifier.PUBLIC),
                        true,
                        true,
                        false);

        JavaFileObject mockFileObject = mock(JavaFileObject.class);
        StringWriter writer = new StringWriter();
        when(mockFileObject.openWriter()).thenReturn(writer);
        when(mMockFiler.createSourceFile(eq(RTS_TEST_REGISTRY_FQCN), any()))
                .thenReturn(mockFileObject);

        when(mMockRoundEnv.getElementsAnnotatedWith(mMockAnnotation))
                .thenReturn((Set) Collections.singleton(disabledClass));

        mProcessor.process(Collections.singleton(mMockAnnotation), mMockRoundEnv);

        String generatedCode = writer.toString();
        assertFalse(generatedCode.contains("\"com.example.DisabledTest\","));
    }

    // --- Helper Mock Builders ---

    private TypeElement createValidMockClass(String fqcn) {
        return createMockTestClass(
                fqcn,
                ElementKind.CLASS,
                NestingKind.TOP_LEVEL,
                EnumSet.of(Modifier.PUBLIC),
                true,
                true,
                true);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private TypeElement createMockTestClass(
            String fqcn,
            ElementKind kind,
            NestingKind nestingKind,
            Set<Modifier> modifiers,
            boolean extendsBaseTest,
            boolean hasContextConstructor,
            boolean enabled) {
        TypeElement testClass = mock(TypeElement.class);
        Name qualifiedName = mock(Name.class);
        when(qualifiedName.toString()).thenReturn(fqcn);
        when(testClass.getQualifiedName()).thenReturn(qualifiedName);
        when(testClass.getKind()).thenReturn(kind);
        when(testClass.getNestingKind()).thenReturn(nestingKind);
        when(testClass.getModifiers()).thenReturn(modifiers);

        TypeMirror classMirror = mock(TypeMirror.class);
        when(testClass.asType()).thenReturn(classMirror);

        // Subtype setup
        TypeElement baseTestType = mock(TypeElement.class);
        TypeMirror baseTestMirror = mock(TypeMirror.class);
        when(baseTestType.asType()).thenReturn(baseTestMirror);
        when(mMockElements.getTypeElement(BASE_TEST_FQCN)).thenReturn(baseTestType);
        when(mMockTypes.isSubtype(classMirror, baseTestMirror)).thenReturn(extendsBaseTest);

        // Constructor setup
        if (hasContextConstructor) {
            ExecutableElement constructor = mock(ExecutableElement.class);
            when(constructor.getKind()).thenReturn(ElementKind.CONSTRUCTOR);
            when(constructor.getModifiers()).thenReturn(EnumSet.of(Modifier.PUBLIC));

            VariableElement contextParam = mock(VariableElement.class);
            TypeMirror contextMirror = mock(TypeMirror.class);
            when(contextMirror.toString()).thenReturn(CONTEXT_FQCN);
            when(contextParam.asType()).thenReturn(contextMirror);

            List<VariableElement> params = Collections.singletonList(contextParam);
            when(constructor.getParameters()).thenReturn((List) params);

            List enclosedList = Collections.singletonList(constructor);
            when(testClass.getEnclosedElements()).thenReturn(enclosedList);

            TypeElement contextType = mock(TypeElement.class);
            when(contextType.asType()).thenReturn(contextMirror);
            when(mMockElements.getTypeElement(CONTEXT_FQCN)).thenReturn(contextType);
            when(mMockTypes.isSameType(contextMirror, contextMirror)).thenReturn(true);
        } else {
            when(testClass.getEnclosedElements()).thenReturn(Collections.emptyList());
        }

        // Annotation mirror setup
        AnnotationMirror annotationMirror = mock(AnnotationMirror.class);
        DeclaredType annotationType = mock(DeclaredType.class);
        when(annotationType.asElement()).thenReturn(mMockAnnotation);
        when(annotationMirror.getAnnotationType()).thenReturn(annotationType);

        ExecutableElement enabledMethod = mock(ExecutableElement.class);
        Name enabledName = mock(Name.class);
        when(enabledName.contentEquals("enabled")).thenReturn(true);
        when(enabledMethod.getSimpleName()).thenReturn(enabledName);

        AnnotationValue enabledValue = mock(AnnotationValue.class);
        when(enabledValue.getValue()).thenReturn(enabled);

        Map<ExecutableElement, AnnotationValue> elementValues =
                Collections.singletonMap(enabledMethod, enabledValue);
        when(mMockElements.getElementValuesWithDefaults(annotationMirror))
                .thenReturn((Map) elementValues);
        when(testClass.getAnnotationMirrors())
                .thenReturn((List) Collections.singletonList(annotationMirror));

        return testClass;
    }
}
