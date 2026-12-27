package com.classchange.support;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.ConfigurableMockMvcBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.setup.MockMvcConfigurer;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

public final class TheWebApp {

    private static final String INSTRUCTOR_HEADER = "X-Instructor-Id";
    private static final String STUDENT_HEADER = "X-Student-Id";
    private static final String WATCHER_PARAM = "studentId";

    private TheWebApp() {
    }

    public static MockMvc signedInAsTheRequestSays(WebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .apply(new TokenForWhoeverTheRequestNames())
                .build();
    }

    public static MockMvc asItIsServed(WebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private static final class TokenForWhoeverTheRequestNames implements MockMvcConfigurer {

        @Override
        public RequestPostProcessor beforeMockMvcCreated(ConfigurableMockMvcBuilder<?> builder,
                                                         WebApplicationContext context) {
            return TokenForWhoeverTheRequestNames::signIn;
        }

        private static MockHttpServletRequest signIn(MockHttpServletRequest request) {
            String instructor = request.getHeader(INSTRUCTOR_HEADER);
            if (instructor != null) {
                return tokenFor(instructor, "instructor").postProcessRequest(request);
            }
            String student = request.getHeader(STUDENT_HEADER);
            if (student != null) {
                return tokenFor(student, "student").postProcessRequest(request);
            }
            String watcher = request.getParameter(WATCHER_PARAM);
            if (watcher != null) {
                return tokenFor(watcher, "student").postProcessRequest(request);
            }
            return request;
        }

        private static RequestPostProcessor tokenFor(String subject, String role) {
            return jwt().jwt(token -> token.subject(subject).claim("role", role));
        }
    }
}
