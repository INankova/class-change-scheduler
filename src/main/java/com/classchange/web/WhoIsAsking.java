package com.classchange.web;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Component
class WhoIsAsking
        implements HandlerMethodArgumentResolver, WebMvcConfigurer, GlobalOperationCustomizer {

    static final String INSTRUCTOR_HEADER = "X-Instructor-Id";
    static final String STUDENT_HEADER = "X-Student-Id";
    static final String WATCHER_PARAM = "studentId";

    WhoIsAsking() {
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(
                Caller.class, Caller.Instructor.class, Caller.Student.class, Caller.Watcher.class);
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(this);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return Caller.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public Caller resolveArgument(MethodParameter parameter, ModelAndViewContainer model,
                                  NativeWebRequest request, WebDataBinderFactory binders)
            throws ServletRequestBindingException {
        Class<?> asked = parameter.getParameterType();
        if (asked == Caller.Instructor.class) {
            return new Caller.Instructor(read(request.getHeader(INSTRUCTOR_HEADER),
                    INSTRUCTOR_HEADER));
        }
        if (asked == Caller.Student.class) {
            return new Caller.Student(read(request.getHeader(STUDENT_HEADER), STUDENT_HEADER));
        }
        return new Caller.Watcher(read(request.getParameter(WATCHER_PARAM), WATCHER_PARAM));
    }

    @Override
    public Operation customize(Operation operation, HandlerMethod handler) {
        for (MethodParameter parameter : handler.getMethodParameters()) {
            howItArrives(parameter.getParameterType()).ifPresent(operation::addParametersItem);
        }
        return operation;
    }

    private static Optional<Parameter> howItArrives(Class<?> asked) {
        if (asked == Caller.Instructor.class) {
            return Optional.of(says(INSTRUCTOR_HEADER, "header"));
        }
        if (asked == Caller.Student.class) {
            return Optional.of(says(STUDENT_HEADER, "header"));
        }
        if (asked == Caller.Watcher.class) {
            return Optional.of(says(WATCHER_PARAM, "query"));
        }
        return Optional.empty();
    }

    private static Parameter says(String name, String where) {
        return new Parameter().name(name).in(where).required(true)
                .schema(new StringSchema().format("uuid"));
    }

    private static UUID read(String value, String named) throws ServletRequestBindingException {
        if (value == null || value.isBlank()) {
            throw new ServletRequestBindingException(
                    "a request needs " + named + " to say who is asking");
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException notAUuid) {
            throw new ServletRequestBindingException(named + " is not an identifier: " + value);
        }
    }
}
