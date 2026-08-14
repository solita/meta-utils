package fi.solita.utils.meta;

import static fi.solita.utils.functional.Collections.newList;
import static fi.solita.utils.functional.Collections.newMutableMap;
import static fi.solita.utils.functional.Collections.newMutableSet;
import static fi.solita.utils.functional.Collections.newSet;
import static fi.solita.utils.functional.Functional.concat;
import static fi.solita.utils.functional.Functional.exists;
import static fi.solita.utils.functional.Functional.filter;
import static fi.solita.utils.functional.Functional.flatMap;
import static fi.solita.utils.functional.Functional.head;
import static fi.solita.utils.functional.Functional.map;
import static fi.solita.utils.functional.Functional.reduce;
import static fi.solita.utils.functional.Functional.zip;
import static fi.solita.utils.functional.FunctionalC.reverse;
import static fi.solita.utils.functional.FunctionalM.groupBy;
import static fi.solita.utils.functional.Predicates.not;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.processing.Messager;
import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.Name;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ErrorType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.NoType;
import javax.lang.model.type.NullType;
import javax.lang.model.type.PrimitiveType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;
import javax.lang.model.util.AbstractTypeVisitor6;
import javax.lang.model.util.Elements;
import javax.lang.model.util.SimpleElementVisitor6;
import javax.lang.model.util.SimpleTypeVisitor6;
import javax.lang.model.util.Types;

import fi.solita.utils.functional.Apply;
import fi.solita.utils.functional.Collections;
import fi.solita.utils.functional.Function;
import fi.solita.utils.functional.Function1;
import fi.solita.utils.functional.Functional;
import fi.solita.utils.functional.Monoids;
import fi.solita.utils.functional.Pred;
import fi.solita.utils.functional.Tuple2;

public abstract class Helpers {

    @SuppressWarnings("rawtypes")
    public static Class GENERATED;
    static {
        try {
            GENERATED = Class.forName("javax.annotation.processing.Generated");
        } catch (ClassNotFoundException e) {
            try {
                GENERATED = Class.forName("javax.annotation.Generated");
            } catch (ClassNotFoundException e1) {
                throw new RuntimeException(e1);
            }
        }
    }
    
    private static final Pattern qNameMatcher = Pattern.compile("([a-zA-Z0-9_]+\\.)+[a-zA-Z0-9_$]+");
    private static final String qNameReplacementString = Matcher.quoteReplacement("{${") + "$0" + Matcher.quoteReplacement("}$}");
    
    public static final String importTypes(CharSequence typesStr) {
        return qNameMatcher.matcher(typesStr).replaceAll(qNameReplacementString);
    }
    
    public static final String importType(Class<?> clazz) {
        return "{${" + clazz.getName() + "}$}";
    }
    
    public static final String containedType(Element e) {
        // FIXME: fancier way to do this?
        String type = qualifiedName.apply(e);
        return containedType(type);
    }
    
    public static final String containedType(TypeMirror t) {
        return containedType(typeMirror2GenericQualifiedName.apply(t));
    }
    
    public static final String containedType(String type) {
        // FIXME: fancier way to do this?
        return type.substring(type.indexOf('<')+1, type.lastIndexOf('>'));
    }
    
    public static final String resolveBoxedGenericType(TypeMirror type, Elements elements) {
        // FIXME: any correct ways to do this?
        String typeStr = type.toString();
        Element elem;
        try {
            elem = elements.getTypeElement(typeStr.replaceAll("<.*>", "").replaceAll("\\[\\]", ""));
        } catch (RuntimeException e) {
            elem = null; // Eclipse sometimes fails here with org.eclipse.jdt.internal.compiler.problem.AbortCompilation
        }
        if (elem != null && elem.getEnclosingElement() != null && elem.getEnclosingElement().getKind() != ElementKind.PACKAGE) {
            typeStr = reverse(reverse(typeStr).replaceFirst("[.]([^<>]*)$", Matcher.quoteReplacement("$") + "$1"));
        }
        return boxed.apply(typeStr);
    }
    
    public static final Function1<String,String> replaceTypeVarWithObject = new Function1<String,String>() {
        @Override
        public String apply(String source) {
            if (source.indexOf('.') == -1) {
                return source.endsWith("[]") ? "Object[]" : "Object";
            }
            return source;
        }
    };
    
    public static final Function1<TypeParameterElement,String> typeParameter2String = new Function1<TypeParameterElement,String>() {
        @Override
        public String apply(TypeParameterElement source) {
            String bound = Functional.mkString(" & ", map(typeMirror2GenericQualifiedName, source.getBounds())).toString();
            return source.getSimpleName().toString() + (bound.equals("java.lang.Object") ? "" : " extends " + bound);
        }
    };
    
    public static final Function1<TypeMirror, String> typeMirror2GenericQualifiedName = new Function1<TypeMirror,String>() {
        private final SimpleTypeVisitor6<List<? extends TypeMirror>, Object> visitor = new SimpleTypeVisitor6<List<? extends TypeMirror>, Object>() {
            @Override
            public List<? extends TypeMirror> visitDeclared(DeclaredType t, Object p) {
                return t.getTypeArguments();
            }
            
            @Override
            public List<? extends TypeMirror> visitArray(ArrayType t, Object p) {
                return t.getComponentType().accept(this, p);
            }
        };
        
        private final Pred<String> notEmpty = new Pred<String>() {
            @Override
            public Boolean apply(String candidate) {
                return !candidate.isEmpty();
            }
        };
        
        @Override
        public String apply(TypeMirror source) {
            String type = typeMirror2QualifiedName.apply(source);
            List<? extends TypeMirror> params = source.accept(visitor, null);
            
            if (params == null) {
                return type;
            } else {
                List<String> p = newList(filter(notEmpty, map(this, params)));
                if (p.isEmpty()) {
                    return type;
                } else {
                    return type + "<" + Functional.mkString(", ", map(boxed, p)) + ">";
                }
            }
        }
    };
    
    public static final Function1<TypeMirror, String> typeMirror2QualifiedName = new Function1<TypeMirror, String>() {
        private final SimpleTypeVisitor6<String, Object> visitor = new SimpleTypeVisitor6<String, Object>() {
            @Override
            public String visitDeclared(DeclaredType t, Object p) {
                return qualifiedName.apply(t.asElement());
            }
            @Override
            public String visitTypeVariable(TypeVariable t, Object p) {
                return qualifiedName.apply(t.asElement());
            }
            public String visitArray(ArrayType t, Object p) {
                return t.getComponentType().accept(this, p) + "[]";
            }
            @Override
            public String visitPrimitive(PrimitiveType t, Object p) {
                return t.toString();
            }
            @Override
            public String visitWildcard(WildcardType t, Object p) {
                String objectClass = Object.class.getName();
                String ext = t.getExtendsBound() != null ? typeMirror2GenericQualifiedName.apply(t.getExtendsBound()) : objectClass;
                String sup = t.getSuperBound() != null ? typeMirror2GenericQualifiedName.apply(t.getSuperBound()) : objectClass;
                return !ext.equals(objectClass) ? "? extends " + ext : !sup.equals(objectClass) ? "? super " + sup : "?";
            }
        };
        
        @Override
        public String apply(TypeMirror source) {
            return source.accept(visitor, null);
        }
    };
    
    public static final Function1<Element, String> simpleName = new Function1<Element, String>() {
        @Override
        public String apply(Element source) {
            return source.getSimpleName().toString();
        }
    };
    
    public static final Function1<Element, ElementKind> kind = new Function1<Element, ElementKind>() {
        @Override
        public ElementKind apply(Element source) {
            return source.getKind();
        }
    };
    
    public static final Function1<Element, TypeMirror> type = new Function1<Element, TypeMirror>() {
        @Override
        public TypeMirror apply(Element source) {
            return source.asType();
        }
    };
    
    public static final Function1<ExecutableElement, List<? extends VariableElement>> parameters = new Function1<ExecutableElement, List<? extends VariableElement>>() {
        @Override
        public List<? extends VariableElement> apply(ExecutableElement source) {
            return source.getParameters();
        }
    };
    
    public static final Function1<Element, Element> enclosingElement = new Function1<Element, Element>() {
        @Override
        public Element apply(Element source) {
            return source.getEnclosingElement();
        }
    };
    
    public static final <T extends TypeParameterElement> Function1<String, String> handleTypeVariables(final List<T> typeParameters) {
        // FIXME: How to "convert" a typeVariable to a concrete class?
        final Map<String, List<T>> bySimpleName = groupBy(simpleName, typeParameters);
        return new Function1<String, String>() {
            @Override
            public String apply(String source) {
                if (!isPrimitive(source)) {
                    List<T> t = bySimpleName.get(source.endsWith("[]") ? source.substring(0, source.length()-2) : source);
                    if (t != null) {
                        TypeMirror tm = head(head(t).getBounds());
                        if (tm.getKind() == TypeKind.TYPEVAR)
                            return Object.class.getName();
                        else
                            return tm.toString();
                    }
                }
                return source;
            }
        };
    }
    
    private static final Set<String> primitiveTypeNames = newSet(int.class.getName(), short.class.getName(), char.class.getName(), byte.class.getName(), long.class.getName(), double.class.getName(), float.class.getName(), boolean.class.getName(), void.class.getName());
    
    public static final boolean isPrimitive(String typename) {
        return primitiveTypeNames.contains(typename);
    }
    
    public static final Function1<Element, String> qualifiedName = new Function1<Element, String>() {
        private final SimpleElementVisitor6<String, Object> visitor = new SimpleElementVisitor6<String, Object>() {
            @Override
            public String visitType(TypeElement e, Object p) {
                return e.getQualifiedName().toString();
            }
            @Override
            public String visitVariable(VariableElement e, Object p) {
                return e.asType().toString();
            }
            @Override
            public String visitTypeParameter(TypeParameterElement e, Object p) {
                return e.getSimpleName().toString();
            }
        };
        
        @Override
        public String apply(Element source) {
            return source.accept(visitor, null);
        }
    };
    
    public static final String getPackageName(Element element) {
        while (!element.getKind().equals(ElementKind.PACKAGE)) {
            element = element.getEnclosingElement();
        }
        return element.accept(packageResolver, null);
    }
    
    private static final SimpleElementVisitor6<String, Object> packageResolver = new SimpleElementVisitor6<String, Object>() {
        @Override
        public String visitPackage(PackageElement e, Object p) {
            return e.getQualifiedName().toString();
        }
    };
    
    public static final Function1<Element, Iterable<Element>> element2Fields = new Function1<Element, Iterable<Element>>() {
        @SuppressWarnings("unchecked")
        @Override
        public Iterable<Element> apply(Element source) {
            return (Iterable<Element>) filter(fields, Workaround.getEnclosedElementsDeclarationOrder(source));
        }
    };
    
    public static final Function1<Element, Iterable<Element>> element2RecordComponents = new Function1<Element, Iterable<Element>>() {
        @SuppressWarnings("unchecked")
        @Override
        public Iterable<Element> apply(Element source) {
            return (Iterable<Element>) filter(recordComponents, Workaround.getEnclosedElementsDeclarationOrder(source));
        }
    };
    
    public static final Function1<Element, Iterable<ExecutableElement>> element2Methods = new Function1<Element, Iterable<ExecutableElement>>() {
        @SuppressWarnings("unchecked")
        @Override
        public Iterable<ExecutableElement> apply(Element source) {
            return (Iterable<ExecutableElement>)(Object)filter(methods, Workaround.getEnclosedElementsDeclarationOrder(source));
        }
    };
    
    public static final Function1<Element, Iterable<ExecutableElement>> element2Constructors = new Function1<Element, Iterable<ExecutableElement>>() {
        @SuppressWarnings("unchecked")
        @Override
        public Iterable<ExecutableElement> apply(Element source) {
            return (Iterable<ExecutableElement>)(Object)filter(constructors, Workaround.getEnclosedElementsDeclarationOrder(source));
        }
    };

    public static final Function1<Element, Iterable<TypeElement>> element2NestedClasses = new Function1<Element, Iterable<TypeElement>>() {
        @SuppressWarnings("unchecked")
        @Override
        public Iterable<TypeElement> apply(Element source) {
            return (Iterable<TypeElement>)(Object)filter(new Pred<Element>() {
                @Override
                public Boolean apply(Element t) {
                    return enums.apply(t) || (classes.apply(t) || interfaces.apply(t)) && staticElements.apply(t);
                }
            }, source.getEnclosedElements());
        }
    };
    
    public static final Function1<String, String> boxed = new Function1<String, String>() {
        @Override
        public String apply(String source) {
            if (source.equals("int")) {
                return "java.lang.Integer";
            } else if (source.equals("short")) {
                return "java.lang.Short";
            } else if (source.equals("char")) {
                return "java.lang.Character";
            } else if (source.equals("byte")) {
                return "java.lang.Byte";
            } else if (source.equals("long")) {
                return "java.lang.Long";
            } else if (source.equals("double")) {
                return "java.lang.Double";
            } else if (source.equals("float")) {
                return "java.lang.Float";
            } else if (source.equals("boolean")) {
                return "java.lang.Boolean";
            } else if (source.equals("void")) {
                return "java.lang.Void";
            }
            return source;
        }
    };
    
    public static final Function1<Element,String> boxedQualifiedName = Function.of(qualifiedName).andThen(boxed);
    
    public static final Pred<Element> fields = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getKind() == ElementKind.FIELD;
        }
    };
    
    public static final Pred<Element> recordComponents = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getKind().name().equals("RECORD_COMPONENT");
        }
    };
    
    public static final Pred<Element> classes = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getKind() == ElementKind.CLASS;
        }
    };
    
    public static final Pred<Element> enums = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getKind() == ElementKind.ENUM;
        }
    };
    
    public static final Pred<Element> interfaces = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getKind() == ElementKind.INTERFACE;
        }
    };
    
    public static final Pred<ExecutableElement> objectMethod = new Pred<ExecutableElement>() {
        @Override
        public Boolean apply(ExecutableElement candidate) {
            return objectMethods.contains(candidate.getSimpleName().toString());
        }
    };
    
    private static final Set<String> objectMethods = newSet("hashCode", "equals", "toString", "finalize", "clone");
    
    public static final Pred<Element> methods = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getKind() == ElementKind.METHOD;
        }
    };
    
    public static final Pred<Element> constructors = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getKind() == ElementKind.CONSTRUCTOR;
        }
    };
    
    public static final Pred<Element> staticElements = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getModifiers().contains(Modifier.STATIC);
        }
    };
    
    public static final Pred<Element> generatedElements = new Pred<Element>() {
        @SuppressWarnings("unchecked")
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getAnnotation(Helpers.GENERATED) != null;
        }
    };
    
    public static final Pred<Element> forcedElements = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getAnnotation(ForceMetadataGeneration.class) != null;
        }
    };
    
    public static final Pred<Object> equalTo(final Object other) {
        return new Pred<Object>() {
            @Override
            public Boolean apply(Object candidate) {
                return candidate.equals(other);
            }   
        };
    }
    
    private static final Pattern hasNonQmarkGenericsPattern = Pattern.compile("<\\s*[^?]");
    
    public static final boolean hasNonQmarkGenerics(String str) {
        return hasNonQmarkGenericsPattern.matcher(str).find();
    }
    
    public static final boolean isInstanceMethod(Element e) {
        return e.getKind() == ElementKind.METHOD && !staticElements.apply(e);
    }
    
    public static final Pred<Element> publicElement = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getModifiers().contains(Modifier.PUBLIC);
        }
    };
    
    public static final Pred<Element> privateElement = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getModifiers().contains(Modifier.PRIVATE);
        }
    };
    
    public static final Pred<Element> staticElement = new Pred<Element>() {
        @Override
        public Boolean apply(Element candidate) {
            return candidate.getModifiers().contains(Modifier.STATIC);
        }
    };
    
    public static final boolean isPrivate(Element e) {
        return e.getModifiers().contains(Modifier.PRIVATE);
    }
    
    public static final boolean isFinal(Element e) {
        return e.getModifiers().contains(Modifier.FINAL);
    }
    
    public static final boolean isAbstract(Element e) {
        return e.getModifiers().contains(Modifier.ABSTRACT);
    }
    
    public static final boolean returnsVoid(ExecutableElement method) {
        return method.getReturnType().getKind() == TypeKind.VOID;
    }
    
    public static final boolean hasRawTypes(Element e) {
        SuppressWarnings suppressWarnings = e.getAnnotation(SuppressWarnings.class);
        return suppressWarnings != null && Functional.contains("rawtypes", suppressWarnings.value());
    }

    
    
    public static final class EnvDependent {
        public final Types typeUtils;
        public final Elements elementUtils;
        public final Messager messager;
        private final Pred<TypeMirror> uncheckedExceptions;

        public EnvDependent(final ProcessingEnvironment env) {
            typeUtils = env.getTypeUtils();
            elementUtils = env.getElementUtils();
            messager = env.getMessager();
            
            this.uncheckedExceptions = new Pred<TypeMirror>() {
                final TypeMirror runtimeException = elementUtils.getTypeElement(RuntimeException.class.getName()).asType();
                final TypeMirror error = elementUtils.getTypeElement(Error.class.getName()).asType();
            
                @Override
                public Boolean apply(TypeMirror candidate) {
                    return typeUtils.isSubtype(candidate, runtimeException) ||
                           typeUtils.isSubtype(candidate, error);
                }
            };
        }
        
        public final boolean isSubtype(TypeMirror type, Class<?> parent) {
            return typeUtils.isSubtype(typeUtils.erasure(type), typeUtils.erasure(elementUtils.getTypeElement(parent.getName()).asType()));
        }
        
        public final boolean isSameType(TypeMirror type, Class<?> other) {
            TypeElement ty = elementUtils.getTypeElement(other.getName());
            if (ty == null) {
                throw new RuntimeException("Cannot determine type for: " + other.getName());
            }
            return typeUtils.isSameType(typeUtils.erasure(type), typeUtils.erasure(ty.asType()));
        }
        
        public final boolean throwsCheckedExceptions(ExecutableElement e) {
            return exists(not(uncheckedExceptions), e.getThrownTypes());
        }
        
        public final Iterable<? extends TypeMirror> ancestorsInheriting(TypeMirror type, final Class<?> clazz) {
            return filter(new Pred<TypeMirror>() {
                @Override
                public Boolean apply(TypeMirror candidate) {
                    return isSubtype(candidate, clazz);
                }
            }, typeUtils.directSupertypes(type));
        }
    }
    
    public static final Function1<Long,Long> nanosToMillis = new Function1<Long,Long>() {
        @Override
        public Long apply(Long source) {
            return source/1000/1000;
        }
    };

    public static final Class<? extends Member> elementClass(Element e) {
        switch (e.getKind()) {
            case METHOD: return Method.class;
            case FIELD: return Field.class;
            case CONSTRUCTOR: return Constructor.class;
            default: throw new RuntimeException("only suitable for members");
        }
    }
    
    public static final Iterable<? extends TypeParameterElement> allTypeParams(ExecutableElement e) {
        List<? extends TypeParameterElement> typeParameters = e.getTypeParameters();
        if (staticElements.apply(e)) {
            return typeParameters;
        }
        final Set<String> typeParameterNames = newSet(map(simpleName, typeParameters));
        Iterable<? extends TypeParameterElement> enclosingTypeVars = filter(Function.of(simpleName).andThen(new Pred<String>() {
            @Override
            public Boolean apply(String candidate) {
                return !typeParameterNames.contains(candidate);
            }
        }), ((TypeElement)e.getEnclosingElement()).getTypeParameters());
        return concat(enclosingTypeVars, typeParameters);
    }

    /**
     * Relevant type parameters are (those present on the element itself) and (those present on enclosing type if the element is not a nested static class)
     */
    public static final Iterable<? extends TypeParameterElement> relevantTypeParams(ExecutableElement e) {
        List<? extends TypeParameterElement> typeParameters = e.getTypeParameters();
        if (staticElements.apply(e)) {
            return typeParameters;
        }
        
        final Set<String> typeParameterNames = newSet(map(simpleName, typeParameters));
        Iterable<? extends TypeParameterElement> enclosingTypeVars = filter(Function.of(simpleName).andThen(new Pred<String>() {
            @Override
            public Boolean apply(String candidate) {
                return !typeParameterNames.contains(candidate);
            }
        }), ((TypeElement)e.getEnclosingElement()).getTypeParameters());
        if (e.getKind() == ElementKind.CONSTRUCTOR) {
            return concat(enclosingTypeVars, typeParameters);
        }
        final Set<Name> allUsedTypeParameters = allUsedTypeParameters(e);
        return concat(filter(new Pred<TypeParameterElement>() {
                @Override
                public Boolean apply(TypeParameterElement candidate) {
                    return allUsedTypeParameters.contains(candidate.getSimpleName());
                }
            }, enclosingTypeVars), typeParameters);
    }
    
    //private static final Map<String,Pattern> patternCacheForUsedIn = newMap();

    private static final class TV extends AbstractTypeVisitor6<Set<Name>,Set<Name>> {
        private Set<TypeMirror> visited = newMutableSet();
        @Override
        public Set<Name> visitPrimitive(PrimitiveType t, Set<Name> p) {
            return p;
        }
        @Override
        public Set<Name> visitNull(NullType t, Set<Name> p) {
            return p;
        }
        @Override
        public Set<Name> visitArray(ArrayType t, Set<Name> p) {
            return visit(t.getComponentType(), p);
        }
        @Override
        public Set<Name> visitDeclared(DeclaredType t, Set<Name> p) {
            if (visited.contains(t)) {
                return p;
            }
            visited.add(t);
            if (t.getKind() == TypeKind.TYPEVAR) {
                p.add(t.asElement().getSimpleName());
            }
            for (TypeMirror tm: t.getTypeArguments()) {
                visit(tm, p);
            }
            return p;
        }
        @Override
        public Set<Name> visitError(ErrorType t, Set<Name> p) {
            return p;
        }
        @Override
        public Set<Name> visitTypeVariable(TypeVariable t, Set<Name> p) {
            if (visited.contains(t)) {
                return p;
            }
            visited.add(t);
            p.add(t.asElement().getSimpleName());
            visit(t.getLowerBound(), p);
            visit(t.getUpperBound(), p);
            return p;
        }
        @Override
        public Set<Name> visitWildcard(WildcardType t, Set<Name> p) {
            if (t.getExtendsBound() != null) visit(t.getExtendsBound(), p);
            if (t.getSuperBound() != null) visit(t.getSuperBound(), p);
            return p;
        }
        @Override
        public Set<Name> visitExecutable(ExecutableType t, Set<Name> p) {
            visit(t.getReturnType(), p);
            for (TypeMirror tm: t.getParameterTypes()) {
                visit(tm, p);
            }
            for (TypeMirror tm: t.getThrownTypes()) {
                visit(tm, p);
            }
            for (TypeMirror tm: t.getTypeVariables()) {
                visit(tm, p);
            }
            return p;
        }
        @Override
        public Set<Name> visitNoType(NoType t, Set<Name> p) {
            return p;
        }
        @Override
        public Set<Name> visitUnknown(TypeMirror t, Set<Name> p) {
            try {
                Class<?> union = Class.forName("javax.lang.model.type.UnionType");
                if (union.isInstance(t)) {
                    return p;
                }
            } catch (ClassNotFoundException e) {
                throw new RuntimeException(e);
            }
            try {
                Class<?> intersection = Class.forName("javax.lang.model.type.IntersectionType");
                if (intersection.isInstance(t)) {
                    @SuppressWarnings("unchecked")
                    List<TypeMirror> bounds = (List<TypeMirror>) intersection.getMethod("getBounds").invoke(t);
                    for (TypeMirror tm: bounds) {
                        visit(tm, p);
                    }
                    return p;
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return super.visitUnknown(t, p);
        }
    };
    
    public static final Set<Name> allUsedTypeParameters(ExecutableElement e) {
        return new TV().visit(e.asType(), Collections.<Name>newMutableSet());
    }
    
    /*public static final Pred<TypeParameterElement> usedIn(final ExecutableElement e) {
        Iterable<TypeMirror> allTypeMirrors = cons(e.getReturnType(), map(e.getParameters(), type));
        Iterable<String> typeVars = map(e.getTypeParameters(), typeParameterElement2string);
        final String s = "." + Functional.mkString(".", concat(typeVars, map(allTypeMirrors, typeMirror2GenericQualifiedName))) + ".";
        return new Pred<TypeParameterElement>() {
            @Override
            public Boolean apply(TypeParameterElement candidate) {
                String name = simpleName.apply(candidate);
                Pattern pat = patternCacheForUsedIn.get(name);
                if (pat == null) {
                    pat = Pattern.compile(".*[^a-zA-Z0-9_$]" + Pattern.quote(name) + "[^a-zA-Z0-9_$].*");
                    patternCacheForUsedIn.put(name, pat);
                }
                return pat.matcher(s).matches();
            }
        };
    }
    
    private static final Apply<TypeParameterElement,String> typeParameterElement2string = new Apply<TypeParameterElement,String>() {
        @Override
        public String apply(TypeParameterElement source) {
            return source.getSimpleName() + "<" + Functional.mkString("-", map(source.getBounds(), typeMirror2GenericQualifiedName)) + ">";
        }
    };*/

    public static final String resolveVisibility(Element e) {
        Set<Modifier> modifiers = e.getModifiers();
        return modifiers.contains(Modifier.PUBLIC) ? "public " : 
               modifiers.contains(Modifier.PROTECTED) ? "protected " :
               // change privates into package-visibility so that the actual owning class can use them
               "";
    }
    
    public static final Iterable<String> parameterTypesAsClasses(ExecutableElement element, List<? extends TypeParameterElement> relevantTypeParams) {
        return map(qualifiedName.andThen(handleTypeVariables(relevantTypeParams).andThen(removeGenericPart)), element.getParameters());
    }
    
    public static final Function1<String,String> removeGenericPart = new Function1<String,String>() {
        @Override
        public String apply(String source) {
            int i = source.indexOf('<');
            return i == -1 ? source : source.substring(0, i);
        }
    };
    
    public static final String elementGenericQualifiedName(TypeElement enclosingElement) {
        return qualifiedName.apply(enclosingElement) + (enclosingElement.getTypeParameters().isEmpty() ? "" : "<" + Functional.mkString(", ", map(qualifiedName, enclosingElement.getTypeParameters())) + ">");
    }
    
    public static final Iterable<String> paramsWithCast(List<? extends VariableElement> parameters, final boolean isPrivate) {
        Iterable<String> argCasts = map(new Apply<VariableElement, String>() {
            @Override
            public String apply(VariableElement source) {
                return isPrivate ? "(Object)" :
                       source.asType().getKind().isPrimitive() ? "(" + qualifiedName.apply(source) + ")" :
                       "";
            }
        }, parameters);
        return map(join, zip(argCasts, map(simpleName, parameters)));
    }
    
    public static final Pred<Element> withAnnotations(final String classNames, final boolean includeNested) {
        final Set<String> className = newSet(classNames.split(","));
        return new Pred<Element>() {
            @Override
            public Boolean apply(final Element e) {
                return acc(e, Collections.<Element>newMutableSet());
            }
            
            private boolean acc(final Element e, final Set<Element> visited) {
                if (visited.contains(e)) {
                    return false;
                }
                visited.add(e);
                
                Iterable<AnnotationMirror> constructorAnnotations;
                Iterable<AnnotationMirror> methodAnnotations;
                Iterable<AnnotationMirror> fieldAnnotations;
                Iterable<AnnotationMirror> recordComponentAnnotations;
                if (includeNested) {
                    for (TypeElement n: element2NestedClasses.apply(e)) {
                        if (acc(n, visited)) {
                            // annotation exists on a nested class
                            return true;
                        }
                    }
                    constructorAnnotations = flatMap(new Apply<ExecutableElement,List<? extends AnnotationMirror>>() {
                        @Override
                        public List<? extends AnnotationMirror> apply(ExecutableElement source) {
                            return source.getAnnotationMirrors();
                        }}, element2Constructors.apply(e));
                    methodAnnotations = flatMap(new Apply<ExecutableElement,List<? extends AnnotationMirror>>() {
                        @Override
                        public List<? extends AnnotationMirror> apply(ExecutableElement source) {
                            return source.getAnnotationMirrors();
                        }}, element2Methods.apply(e));
                    fieldAnnotations = flatMap(new Apply<Element,List<? extends AnnotationMirror>>() {
                        @Override
                        public List<? extends AnnotationMirror> apply(Element source) {
                            return source.getAnnotationMirrors();
                        }}, element2Fields.apply(e));
                    recordComponentAnnotations = flatMap(new Apply<Element,List<? extends AnnotationMirror>>() {
                        @Override
                        public List<? extends AnnotationMirror> apply(Element source) {
                            return source.getAnnotationMirrors();
                        }}, element2RecordComponents.apply(e));
                } else {
                    constructorAnnotations = Collections.emptyList();
                    methodAnnotations = Collections.emptyList();
                    fieldAnnotations = Collections.emptyList();
                    recordComponentAnnotations = Collections.emptyList();
                }
                return exists(new Pred<AnnotationMirror>() {
                    @Override
                    public Boolean apply(AnnotationMirror m) {
                        Element elem = m.getAnnotationType().asElement();
                        return className.contains(qualifiedName.apply(elem)) || !elem.equals(e) && acc(elem, visited);
                    }
                }, concat(e.getAnnotationMirrors(), constructorAnnotations, methodAnnotations, fieldAnnotations, recordComponentAnnotations));
            }
        };
    }
    
    public static final <T> Pred<T> instanceOf(final Class<? extends T> clazz) {
        return new Pred<T>() {
            @Override
            public Boolean apply(T candidate) {
                return clazz.isInstance(candidate);
            }
        };
    }
    
    public static final <LEFT> Function1<Map.Entry<? extends LEFT, ?>, LEFT> left() {
        return new Function1<Map.Entry<? extends LEFT, ?>, LEFT>() {
            @Override
            public LEFT apply(Map.Entry<? extends LEFT, ?> source) {
                return source.getKey();
            }
        };
    }

    public static final <RIGHT> Function1<Map.Entry<?, ? extends RIGHT>, RIGHT> right() {
        return new Function1<Map.Entry<?, ? extends RIGHT>, RIGHT>() {
            @Override
            public RIGHT apply(Map.Entry<?, ? extends RIGHT> source) {
                return source.getValue();
            }
        };
    }
    
    public static final Function1<Tuple2<?,?>, String> join = new Function1<Tuple2<?,?>,String>() {
        @Override
        public String apply(Tuple2<?,?> source) {
            return source._1.toString() + source._2.toString();
        }
    };
    
    public static final Function1<Tuple2<?,?>, String> joinWithSpace = new Function1<Tuple2<?,?>,String>() {
        @Override
        public String apply(Tuple2<?,?> source) {
            return source._1.toString() + " " + source._2.toString();
        }
    };
    
    public static final Function1<Object,String> toString = new Function1<Object,String>() {
        @Override
        public String apply(Object source) {
            return source.toString();
        }
    };
    
    public static final Pred<String> endsWith(final String suffix) {
        return new Pred<String>() {
            @Override
            public Boolean apply(String candidate) {
                return candidate.endsWith(suffix);
            }
        };
    }
    
    public static final Pred<String> contains(final char c) {
        return new Pred<String>() {
            @Override
            public Boolean apply(String candidate) {
                return candidate.indexOf(c) != -1;
            }
        };
    }
    
    private static final Map<String,Pattern> patternCacheForTypeVariableReplacer = newMutableMap();

    public static final Function1<String, String> typeVariableReplacer(final List<String> toReplace) {
        return new Function1<String,String>() {
            @Override
            public String apply(String candidate) {
                for (String r: toReplace) {
                    Pattern pat = patternCacheForTypeVariableReplacer.get(r);
                    if (pat == null) {
                        pat = Pattern.compile("([^a-zA-Z0-9_])([?]\\s*(?:extends|super)\\s+)?" + Pattern.quote(r) + "([^a-zA-Z0-9_])");
                        patternCacheForTypeVariableReplacer.put(r, pat);
                    }
                    candidate = pat.matcher(candidate).replaceAll("$1?$3");
                }
                return candidate;
            }
        };
    }

    public static final Function1<Iterable<Long>,Long> iterableSum = new Function1<Iterable<Long>,Long>() {
        @Override
        public Long apply(Iterable<Long> source) {
            return reduce(Monoids.longSum, source);
        }
    };

    public static final Function1<CharSequence, String> padding = prepend("  ");
    
    public static final Function1<CharSequence, String> append(final CharSequence suffix) { 
        return new Function1<CharSequence, String>() {
            @Override
            public final String apply(CharSequence source) {
                return source == null ? null : source.toString() + suffix;
            }
        };
    }
    
    public static final Function1<CharSequence, String> prepend(final CharSequence prefix) { 
        return new Function1<CharSequence, String>() {
            @Override
            public final String apply(CharSequence source) {
                return prefix + source.toString();
            }
        };
    }
}
