package com.classchange.support;

import java.io.PrintWriter;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sql.DataSource;

public class CountingDataSource implements DataSource {

    private final DataSource delegate;
    private final List<String> executed = new ArrayList<>();
    private final AtomicBoolean counting = new AtomicBoolean();

    public CountingDataSource(DataSource delegate) {
        this.delegate = delegate;
    }

    public List<String> countWhile(Runnable work) {
        synchronized (executed) {
            executed.clear();
        }
        counting.set(true);
        try {
            work.run();
        } finally {
            counting.set(false);
        }
        synchronized (executed) {
            return List.copyOf(executed);
        }
    }

    private void record(String sql) {
        if (counting.get()) {
            synchronized (executed) {
                executed.add(sql);
            }
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        return watch(delegate.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return watch(delegate.getConnection(username, password));
    }

    private Connection watch(Connection connection) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[] { Connection.class },
                new Watching(connection, null));
    }

    private final class Watching implements InvocationHandler {

        private final Object target;
        private final String preparedSql;

        private Watching(Object target, String preparedSql) {
            this.target = target;
            this.preparedSql = preparedSql;
        }

        @Override
        public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args)
                throws Throwable {
            Object answer;
            try {
                answer = method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
            if (method.getName().startsWith("execute")) {
                record(preparedSql != null ? preparedSql : firstString(args));
            }
            if (answer instanceof Statement statement) {
                return Proxy.newProxyInstance(Statement.class.getClassLoader(),
                        interfacesOf(statement), new Watching(statement, firstString(args)));
            }
            return answer;
        }
    }

    private static Class<?>[] interfacesOf(Statement statement) {
        return statement instanceof java.sql.CallableStatement
                ? new Class<?>[] { java.sql.CallableStatement.class }
                : statement instanceof java.sql.PreparedStatement
                        ? new Class<?>[] { java.sql.PreparedStatement.class }
                        : new Class<?>[] { Statement.class };
    }

    private static String firstString(Object[] args) {
        if (args != null) {
            for (Object argument : args) {
                if (argument instanceof String text) {
                    return text;
                }
            }
        }
        return "<no sql>";
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        return delegate.unwrap(type);
    }

    @Override
    public boolean isWrapperFor(Class<?> type) throws SQLException {
        return delegate.isWrapperFor(type);
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return delegate.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        delegate.setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        delegate.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return delegate.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() {
        return Logger.getLogger(CountingDataSource.class.getName());
    }
}
