package com.bryanfriedman.rewrite.collections;

import lombok.EqualsAndHashCode;
import lombok.Value;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.TypeUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Value
@EqualsAndHashCode(callSuper = false)
public class VectorToArrayListWithGenerics extends Recipe {

    @Override
    public String getDisplayName() {
        return "Replace raw Vector with parameterized ArrayList";
    }

    @Override
    public String getDescription() {
        return "Replaces raw Vector declarations with ArrayList and infers element types from local usage.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return new JavaIsoVisitor<ExecutionContext>() {
            MethodTypeInfo currentInfo;

            @Override
            public J.MethodDeclaration visitMethodDeclaration(J.MethodDeclaration method, ExecutionContext ctx) {
                MethodTypeInfo previous = currentInfo;
                currentInfo = MethodTypeInfo.collect(method);
                try {
                    return super.visitMethodDeclaration(method, ctx);
                } finally {
                    currentInfo = previous;
                }
            }

            @Override
            public J.VariableDeclarations visitVariableDeclarations(J.VariableDeclarations multi, ExecutionContext ctx) {
                J.VariableDeclarations vd = super.visitVariableDeclarations(multi, ctx);
                if (currentInfo == null || vd.getTypeExpression() == null) {
                    return vd;
                }

                if (!isRawVector(vd.getTypeExpression().getType())) {
                    return vd;
                }

                List<J.VariableDeclarations.NamedVariable> vars = vd.getVariables();
                if (vars.isEmpty()) {
                    return vd;
                }

                String varName = vars.get(0).getSimpleName();
                TypeSpec elementType = currentInfo.elementTypeByVar.getOrDefault(varName, TypeSpec.objectType());

                maybeRemoveImport("java.util.Vector");
                maybeAddImport("java.util.ArrayList");
                elementType.addImports(this);

                String typeSource = "ArrayList<" + elementType.toSource() + ">";
                if (vd.getTypeExpression() instanceof J.Identifier) {
                    JavaTemplate typeTemplate = JavaTemplate.builder(typeSource).build();
                    vd = typeTemplate.apply(getCursor(), ((J.Identifier) vd.getTypeExpression()).getCoordinates().replace());
                }

                for (int i = 0; i < vars.size(); i++) {
                    J.VariableDeclarations.NamedVariable var = vars.get(i);
                    Expression init = var.getInitializer();
                    if (init instanceof J.NewClass && isVectorNewClass((J.NewClass) init)) {
                        J.NewClass nc = (J.NewClass) init;
                        JavaTemplate newTemplate = newArrayListTemplate(nc.getArguments().size());
                        J.NewClass updatedInit = newTemplate.apply(getCursor(), nc.getCoordinates().replace(), nc.getArguments().toArray());
                        vars.set(i, var.withInitializer(updatedInit));
                    } else if (init instanceof J.TypeCast) {
                        J.TypeCast cast = (J.TypeCast) init;
                        if (isRawVector(cast.getClazz().getType())) {
                            String castTemplateSource = "(ArrayList<" + elementType.toSource() + ">) #{any()}";
                            JavaTemplate castTemplate = JavaTemplate.builder(castTemplateSource)
                                .imports("java.util.ArrayList")
                                .build();
                            Expression updated = castTemplate.apply(getCursor(), cast.getCoordinates().replace(), cast.getExpression());
                            vars.set(i, var.withInitializer(updated));
                        }
                    }
                }

                return vd.withVariables(vars);
            }

            private JavaTemplate newArrayListTemplate(int argCount) {
                if (argCount == 0) {
                    return JavaTemplate.builder("new ArrayList<>()")
                        .imports("java.util.ArrayList")
                        .build();
                }
                StringBuilder template = new StringBuilder("new ArrayList<>(");
                for (int i = 0; i < argCount; i++) {
                    if (i > 0) {
                        template.append(", ");
                    }
                    template.append("#{any()}");
                }
                template.append(")");
                return JavaTemplate.builder(template.toString())
                    .imports("java.util.ArrayList")
                    .build();
            }

            private boolean isVectorNewClass(J.NewClass nc) {
                if (nc.getClazz() == null) {
                    return false;
                }
                return isRawVector(nc.getClazz().getType());
            }
        };
    }

    private static boolean isRawVector(JavaType type) {
        JavaType.FullyQualified fq = TypeUtils.asFullyQualified(type);
        if (fq == null || !"java.util.Vector".equals(fq.getFullyQualifiedName())) {
            return false;
        }
        if (!(fq instanceof JavaType.Class)) {
            return true;
        }
        JavaType.Class clazz = (JavaType.Class) fq;
        return clazz.getTypeParameters() == null || clazz.getTypeParameters().isEmpty();
    }

    private static class MethodTypeInfo {
        final Map<String, TypeSpec> elementTypeByVar = new HashMap<>();
        final Map<String, String> derivedFromGet = new HashMap<>();
        final Set<String> vectorVars = new HashSet<>();

        static MethodTypeInfo collect(J.MethodDeclaration method) {
            MethodTypeInfo info = new MethodTypeInfo();
            new JavaIsoVisitor<MethodTypeInfo>() {
                @Override
                public J.VariableDeclarations visitVariableDeclarations(J.VariableDeclarations multi, MethodTypeInfo ctx) {
                    J.VariableDeclarations vd = super.visitVariableDeclarations(multi, ctx);
                    if (vd.getTypeExpression() != null && isRawVector(vd.getTypeExpression().getType())) {
                        for (J.VariableDeclarations.NamedVariable var : vd.getVariables()) {
                            ctx.vectorVars.add(var.getSimpleName());
                            Expression init = var.getInitializer();
                            if (init instanceof J.TypeCast) {
                                recordDerivedFromGet(ctx, var.getSimpleName(), (J.TypeCast) init);
                            } else if (init instanceof J.MethodInvocation) {
                                recordDerivedFromGet(ctx, var.getSimpleName(), (J.MethodInvocation) init);
                            }
                        }
                    }
                    return vd;
                }

                @Override
                public J.Assignment visitAssignment(J.Assignment assignment, MethodTypeInfo ctx) {
                    J.Assignment a = super.visitAssignment(assignment, ctx);
                    if (a.getVariable() instanceof J.Identifier) {
                        String varName = ((J.Identifier) a.getVariable()).getSimpleName();
                        if (ctx.vectorVars.contains(varName)) {
                            Expression init = a.getAssignment();
                            if (init instanceof J.TypeCast) {
                                recordDerivedFromGet(ctx, varName, (J.TypeCast) init);
                            } else if (init instanceof J.MethodInvocation) {
                                recordDerivedFromGet(ctx, varName, (J.MethodInvocation) init);
                            }
                        }
                    }
                    return a;
                }

                @Override
                public J.MethodInvocation visitMethodInvocation(J.MethodInvocation method, MethodTypeInfo ctx) {
                    J.MethodInvocation mi = super.visitMethodInvocation(method, ctx);
                    if (!(mi.getSelect() instanceof J.Identifier)) {
                        return mi;
                    }
                    String varName = ((J.Identifier) mi.getSelect()).getSimpleName();
                    if (!ctx.vectorVars.contains(varName)) {
                        return mi;
                    }

                    String name = mi.getSimpleName();
                    if (isAddLike(name)) {
                        List<Expression> args = mi.getArguments();
                        if (!args.isEmpty()) {
                            Expression arg = args.get(args.size() - 1);
                            TypeSpec argType = TypeSpec.fromJavaType(arg.getType());
                            if (argType != null) {
                                ctx.elementTypeByVar.merge(varName, argType, MethodTypeInfo::mergeTypes);
                            }
                        }
                    }
                    return mi;
                }

                private boolean isAddLike(String name) {
                    return "add".equals(name)
                        || "addElement".equals(name)
                        || "insertElementAt".equals(name)
                        || "setElementAt".equals(name)
                        || "set".equals(name);
                }

                private void recordDerivedFromGet(MethodTypeInfo ctx, String varName, J.TypeCast cast) {
                    if (!isRawVector(cast.getClazz().getType())) {
                        return;
                    }
                    if (cast.getExpression() instanceof J.MethodInvocation) {
                        recordDerivedFromGet(ctx, varName, (J.MethodInvocation) cast.getExpression());
                    }
                }

                private void recordDerivedFromGet(MethodTypeInfo ctx, String varName, J.MethodInvocation mi) {
                    if (!(mi.getSelect() instanceof J.Identifier)) {
                        return;
                    }
                    String select = ((J.Identifier) mi.getSelect()).getSimpleName();
                    if (!("get".equals(mi.getSimpleName()) || "elementAt".equals(mi.getSimpleName()))) {
                        return;
                    }
                    if (ctx.vectorVars.contains(select)) {
                        ctx.derivedFromGet.put(varName, select);
                    }
                }
            }.visit(method, info);

            boolean updated;
            do {
                updated = false;
                for (Map.Entry<String, String> rel : info.derivedFromGet.entrySet()) {
                    String child = rel.getKey();
                    String parent = rel.getValue();
                    TypeSpec childType = info.elementTypeByVar.get(child);
                    if (childType == null) {
                        continue;
                    }
                    TypeSpec parentElementType = TypeSpec.arrayListOf(childType);
                    TypeSpec existing = info.elementTypeByVar.get(parent);
                    TypeSpec merged = mergeTypes(existing, parentElementType);
                    if (!Objects.equals(existing, merged)) {
                        info.elementTypeByVar.put(parent, merged);
                        updated = true;
                    }
                }
            } while (updated);

            return info;
        }

        private static TypeSpec mergeTypes(TypeSpec existing, TypeSpec incoming) {
            if (existing == null) {
                return incoming;
            }
            if (existing.equals(incoming)) {
                return existing;
            }
            return TypeSpec.objectType();
        }
    }

    private static class TypeSpec {
        final String fullyQualifiedName;
        final List<TypeSpec> typeArguments;

        TypeSpec(String fullyQualifiedName, List<TypeSpec> typeArguments) {
            this.fullyQualifiedName = fullyQualifiedName;
            this.typeArguments = typeArguments;
        }

        static TypeSpec objectType() {
            return new TypeSpec("java.lang.Object", Collections.emptyList());
        }

        static TypeSpec arrayListOf(TypeSpec element) {
            return new TypeSpec("java.util.ArrayList", Collections.singletonList(element));
        }

        static TypeSpec fromJavaType(JavaType type) {
            if (type == null) {
                return null;
            }
            if (type instanceof JavaType.Primitive) {
                JavaType.Primitive p = (JavaType.Primitive) type;
                if (p == JavaType.Primitive.String) {
                    return new TypeSpec("java.lang.String", Collections.emptyList());
                }
                return null;
            }
            JavaType.FullyQualified fq = TypeUtils.asFullyQualified(type);
            if (fq == null) {
                return null;
            }
            String fqn = fq.getFullyQualifiedName();
            if ("java.util.Vector".equals(fqn) || "java.util.ArrayList".equals(fqn)) {
                return null;
            }
            return new TypeSpec(fqn, Collections.emptyList());
        }

        void addImports(JavaIsoVisitor<?> visitor) {
            if (!"java.lang.Object".equals(fullyQualifiedName)) {
                visitor.maybeAddImport(fullyQualifiedName);
            }
            for (TypeSpec arg : typeArguments) {
                arg.addImports(visitor);
            }
        }

        String toSource() {
            String simple = simpleName(fullyQualifiedName);
            if (typeArguments.isEmpty()) {
                return simple;
            }
            StringBuilder sb = new StringBuilder(simple).append("<");
            for (int i = 0; i < typeArguments.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(typeArguments.get(i).toSource());
            }
            sb.append(">");
            return sb.toString();
        }

        private String simpleName(String fqn) {
            int idx = fqn.lastIndexOf('.');
            return idx == -1 ? fqn : fqn.substring(idx + 1);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof TypeSpec)) {
                return false;
            }
            TypeSpec typeSpec = (TypeSpec) o;
            return Objects.equals(fullyQualifiedName, typeSpec.fullyQualifiedName)
                && Objects.equals(typeArguments, typeSpec.typeArguments);
        }

        @Override
        public int hashCode() {
            return Objects.hash(fullyQualifiedName, typeArguments);
        }
    }
}
