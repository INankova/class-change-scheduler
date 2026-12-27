package com.classchange.web;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.core.MethodParameter;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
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
    static final String TICKET_PARAM = "ticket";
    static final String ROLE_CLAIM = "role";
    static final String INSTRUCTOR = "instructor";
    static final String STUDENT = "student";

    private final boolean headersSayWhoIsAsking;
    private final StreamTickets tickets;

    WhoIsAsking(Environment environment, StreamTickets tickets) {
        this.headersSayWhoIsAsking = environment.acceptsProfiles(Profiles.of("dev"));
        this.tickets = tickets;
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
        if (asked == Caller.Watcher.class) {
            return new Caller.Watcher(tickets.whoeverHolds(
                    request.getParameter(TICKET_PARAM)));
        }
        return headersSayWhoIsAsking ? whatTheRequestClaims(asked, request) : whoTheTokenIs(asked);
    }

    private static Caller whoTheTokenIs(Class<?> asked) {
        Jwt token = theTokenInHand();
        UUID id = identifierIn(token);
        if (asked == Caller.Instructor.class) {
            return new Caller.Instructor(withRole(INSTRUCTOR, token, id));
        }
        return new Caller.Student(withRole(STUDENT, token, id));
    }

    private static Jwt theTokenInHand() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt token)) {
            throw CallerRefusedException.theTokenNamesNobodyThisSystemKnows("nobody");
        }
        return token;
    }

    private static UUID identifierIn(Jwt token) {
        try {
            return UUID.fromString(token.getSubject());
        } catch (IllegalArgumentException | NullPointerException notOneOfOurs) {
            throw CallerRefusedException.theTokenNamesNobodyThisSystemKnows(
                    String.valueOf(token.getSubject()));
        }
    }

    private static UUID withRole(String asked, Jwt token, UUID id) {
        String carried = token.getClaimAsString(ROLE_CLAIM);
        if (!asked.equalsIgnoreCase(carried)) {
            throw CallerRefusedException.thisIsNotTheRoleTheTokenCarries(asked, carried);
        }
        return id;
    }

    private static Caller whatTheRequestClaims(Class<?> asked, NativeWebRequest request)
            throws ServletRequestBindingException {
        if (asked == Caller.Instructor.class) {
            return new Caller.Instructor(read(request.getHeader(INSTRUCTOR_HEADER),
                    INSTRUCTOR_HEADER));
        }
        return new Caller.Student(read(request.getHeader(STUDENT_HEADER), STUDENT_HEADER));
    }

    @Override
    public Operation customize(Operation operation, HandlerMethod handler) {
        for (MethodParameter parameter : handler.getMethodParameters()) {
            if (parameter.getParameterType() == Caller.Watcher.class) {
                return operation.addParametersItem(new Parameter()
                        .name(TICKET_PARAM)
                        .in("query")
                        .required(true)
                        .description("a ticket from /api/notifications/stream-ticket, good once"
                                + " and only for the next "
                                + StreamTickets.GOOD_FOR.toSeconds() + " seconds")
                        .schema(new StringSchema()));
            }
            if (Caller.class.isAssignableFrom(parameter.getParameterType())) {
                operation.addSecurityItem(
                        new SecurityRequirement().addList(TheDoor.BEARER_TOKEN));
                return operation;
            }
        }
        return operation;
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
