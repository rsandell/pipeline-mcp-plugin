package io.jenkins.plugins.mcp.pipeline;

import com.cloudbees.hudson.plugins.folder.Folder;
import hudson.Extension;
import hudson.model.Descriptor;
import hudson.model.TopLevelItem;
import io.jenkins.plugins.mcp.server.McpServerExtension;
import io.jenkins.plugins.mcp.server.annotation.Tool;
import io.jenkins.plugins.mcp.server.annotation.ToolParam;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.Part;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.UnsupportedEncodingException;
import java.security.Principal;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import jenkins.model.Jenkins;
import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
import org.jenkinsci.plugins.workflow.cps.GlobalVariable;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.kohsuke.stapler.RequestImpl;
import org.kohsuke.stapler.Stapler;

@Extension
public class PipelineExtension implements McpServerExtension {

    @Override
    public List<McpServerFeatures.SyncResourceSpecification> getSyncResources() {
        Map<String, Object> vars = StreamSupport.stream(GlobalVariable.ALL.spliterator(), false)
                .collect(Collectors.toMap(GlobalVariable::getName, gv -> {
                    try {
                        return getHelp(gv);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    } catch (ServletException e) {
                        throw new RuntimeException(e);
                    }
                }));

        McpServerFeatures.SyncResourceSpecification globalVariablesSpec =
                new McpServerFeatures.SyncResourceSpecification(
                        McpSchema.Resource.builder()
                                .uri("pipeline/global-variables")
                                .name("Global Variables")
                                .title("Global Pipeline Variables")
                                .description("Global variables available in Jenkins Pipeline scripts")
                                .meta(vars)
                                .build(),
                        (mcpSyncServerExchange, readResourceRequest) -> null);
        return List.of(globalVariablesSpec);
    }

    private String getHelp(GlobalVariable gv) throws IOException, ServletException {
        DummyRequest request = new DummyRequest();
        var d = new RequestImpl(Stapler.getCurrent(), request, Collections.emptyList(), null)
                .getView(gv.getClass(), "help");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DummyResponse response = new DummyResponse(bos);
        d.forward(request, response);
        return bos.toString(response.charset);
    }

    @Tool(description = "Retrieves the pipeline script of a Jenkins Pipeline job")
    public String getPipelineScript(
            @ToolParam(description = "Job full name of the Jenkins job (e.g., 'folder/job-name')") String fullName)
            throws FileNotFoundException {
        WorkflowJob job = Jenkins.get().getItemByFullName(fullName, WorkflowJob.class);
        if (job == null) {
            // Try to find the job in folders
            throw new FileNotFoundException("No scripted pipeline job with the name " + fullName + " found");
        }
        if (job.getDefinition() instanceof CpsFlowDefinition definition) {
            return definition.getScript();
        }
        return null;
    }

    @Tool(description = "Creates a new Jenkins Pipeline job with the given pipeline script")
    public WorkflowJob createPipelineJob(
            @ToolParam(description = "Job full name of the Jenkins job (e.g., 'folder/job-name')") String fullName,
            @ToolParam(description = "The pipeline script, can be a declarative pipeline as well") String script)
            throws IOException, Descriptor.FormException {
        WorkflowJob j = null;
        Jenkins jenkins = Jenkins.get();
        if (fullName.contains("/")) {
            String folderName = fullName.substring(0, fullName.lastIndexOf("/"));
            String jobName = fullName.substring(fullName.lastIndexOf("/") + 1);
            var folder = jenkins.getItem(folderName, jenkins, Folder.class);
            if (folder != null) {
                j = folder.createProject(WorkflowJob.class, jobName);
            } else {
                throw new FileNotFoundException("Folder " + folderName + " not found");
            }
        } else {
            j = jenkins.createProject(WorkflowJob.class, fullName);
        }
        j.checkPermission(TopLevelItem.CONFIGURE);
        j.setDefinition(new CpsFlowDefinition(script, true));
        j.save();
        return j;
    }

    @Tool(description = "Updates the pipeline script of an existing Jenkins Pipeline job")
    public WorkflowJob updatePipelineScript(
            @ToolParam(description = "Job full name of the Jenkins job (e.g., 'folder/job-name')") String fullName,
            @ToolParam(description = "The pipeline script, can be a declarative pipeline as well") String script)
            throws IOException, Descriptor.FormException {
        WorkflowJob job = Jenkins.get().getItemByFullName(fullName, WorkflowJob.class);
        if (job == null || !(job.getDefinition() instanceof CpsFlowDefinition)) {
            throw new FileNotFoundException("No scripted pipeline job with the name " + fullName + " found");
        }
        job.checkPermission(TopLevelItem.CONFIGURE);
        job.setDefinition(new CpsFlowDefinition(script, true));
        job.save();
        return job;
    }

    private class DummyResponse implements HttpServletResponse {
        private OutputStream out;
        String charset;

        public DummyResponse(OutputStream out) {
            this.out = out;
        }

        @Override
        public void addCookie(Cookie cookie) {}

        @Override
        public boolean containsHeader(String name) {
            return false;
        }

        @Override
        public String encodeURL(String url) {
            return "";
        }

        @Override
        public String encodeRedirectURL(String url) {
            return "";
        }

        @Override
        public String encodeUrl(String url) {
            return "";
        }

        @Override
        public String encodeRedirectUrl(String url) {
            return "";
        }

        @Override
        public void sendError(int sc, String msg) throws IOException {}

        @Override
        public void sendError(int sc) throws IOException {}

        @Override
        public void sendRedirect(String location) throws IOException {}

        @Override
        public void setDateHeader(String name, long date) {}

        @Override
        public void addDateHeader(String name, long date) {}

        @Override
        public void setHeader(String name, String value) {}

        @Override
        public void addHeader(String name, String value) {}

        @Override
        public void setIntHeader(String name, int value) {}

        @Override
        public void addIntHeader(String name, int value) {}

        @Override
        public void setStatus(int sc) {}

        @Override
        public void setStatus(int sc, String sm) {}

        @Override
        public int getStatus() {
            return 0;
        }

        @Override
        public String getHeader(String name) {
            return "";
        }

        @Override
        public Collection<String> getHeaders(String name) {
            return List.of();
        }

        @Override
        public Collection<String> getHeaderNames() {
            return List.of();
        }

        @Override
        public String getCharacterEncoding() {
            return "";
        }

        @Override
        public String getContentType() {
            return "";
        }

        @Override
        public ServletOutputStream getOutputStream() throws IOException {
            return new ServletOutputStream() {
                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setWriteListener(WriteListener writeListener) {}

                @Override
                public void write(int b) throws IOException {
                    out.write(b);
                }
            };
        }

        @Override
        public PrintWriter getWriter() throws IOException {
            return new PrintWriter(out);
        }

        @Override
        public void setCharacterEncoding(String charset) {
            this.charset = charset;
        }

        @Override
        public void setContentLength(int len) {}

        @Override
        public void setContentLengthLong(long len) {}

        @Override
        public void setContentType(String type) {}

        @Override
        public void setBufferSize(int size) {}

        @Override
        public int getBufferSize() {
            return 0;
        }

        @Override
        public void flushBuffer() throws IOException {}

        @Override
        public void resetBuffer() {}

        @Override
        public boolean isCommitted() {
            return false;
        }

        @Override
        public void reset() {}

        @Override
        public void setLocale(Locale loc) {}

        @Override
        public Locale getLocale() {
            return null;
        }
    }

    private class DummyRequest implements HttpServletRequest {

        @Override
        public String getAuthType() {
            return "";
        }

        @Override
        public Cookie[] getCookies() {
            return new Cookie[0];
        }

        @Override
        public long getDateHeader(String name) {
            return 0;
        }

        @Override
        public String getHeader(String name) {
            return "";
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return null;
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            return null;
        }

        @Override
        public int getIntHeader(String name) {
            return 0;
        }

        @Override
        public String getMethod() {
            return "";
        }

        @Override
        public String getPathInfo() {
            return "";
        }

        @Override
        public String getPathTranslated() {
            return "";
        }

        @Override
        public String getContextPath() {
            return "";
        }

        @Override
        public String getQueryString() {
            return "";
        }

        @Override
        public String getRemoteUser() {
            return "";
        }

        @Override
        public boolean isUserInRole(String role) {
            return false;
        }

        @Override
        public Principal getUserPrincipal() {
            return null;
        }

        @Override
        public String getRequestedSessionId() {
            return "";
        }

        @Override
        public String getRequestURI() {
            return "";
        }

        @Override
        public StringBuffer getRequestURL() {
            return null;
        }

        @Override
        public String getServletPath() {
            return "";
        }

        @Override
        public HttpSession getSession(boolean create) {
            return null;
        }

        @Override
        public HttpSession getSession() {
            return null;
        }

        @Override
        public String changeSessionId() {
            return "";
        }

        @Override
        public boolean isRequestedSessionIdValid() {
            return false;
        }

        @Override
        public boolean isRequestedSessionIdFromCookie() {
            return false;
        }

        @Override
        public boolean isRequestedSessionIdFromURL() {
            return false;
        }

        @Override
        public boolean isRequestedSessionIdFromUrl() {
            return false;
        }

        @Override
        public boolean authenticate(HttpServletResponse response) throws IOException, ServletException {
            return false;
        }

        @Override
        public void login(String username, String password) throws ServletException {}

        @Override
        public void logout() throws ServletException {}

        @Override
        public Collection<Part> getParts() throws IOException, ServletException {
            return List.of();
        }

        @Override
        public Part getPart(String name) throws IOException, ServletException {
            return null;
        }

        @Override
        public <T extends HttpUpgradeHandler> T upgrade(Class<T> handlerClass) throws IOException, ServletException {
            return null;
        }

        @Override
        public Object getAttribute(String name) {
            return null;
        }

        @Override
        public Enumeration<String> getAttributeNames() {
            return null;
        }

        @Override
        public String getCharacterEncoding() {
            return "";
        }

        @Override
        public void setCharacterEncoding(String env) throws UnsupportedEncodingException {}

        @Override
        public int getContentLength() {
            return 0;
        }

        @Override
        public long getContentLengthLong() {
            return 0;
        }

        @Override
        public String getContentType() {
            return "";
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            return null;
        }

        @Override
        public String getParameter(String name) {
            return "";
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return null;
        }

        @Override
        public String[] getParameterValues(String name) {
            return new String[0];
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            return Map.of();
        }

        @Override
        public String getProtocol() {
            return "";
        }

        @Override
        public String getScheme() {
            return "";
        }

        @Override
        public String getServerName() {
            return "";
        }

        @Override
        public int getServerPort() {
            return 0;
        }

        @Override
        public BufferedReader getReader() throws IOException {
            return null;
        }

        @Override
        public String getRemoteAddr() {
            return "";
        }

        @Override
        public String getRemoteHost() {
            return "";
        }

        @Override
        public void setAttribute(String name, Object o) {}

        @Override
        public void removeAttribute(String name) {}

        @Override
        public Locale getLocale() {
            return null;
        }

        @Override
        public Enumeration<Locale> getLocales() {
            return null;
        }

        @Override
        public boolean isSecure() {
            return false;
        }

        @Override
        public RequestDispatcher getRequestDispatcher(String path) {
            return null;
        }

        @Override
        public String getRealPath(String path) {
            return "";
        }

        @Override
        public int getRemotePort() {
            return 0;
        }

        @Override
        public String getLocalName() {
            return "";
        }

        @Override
        public String getLocalAddr() {
            return "";
        }

        @Override
        public int getLocalPort() {
            return 0;
        }

        @Override
        public ServletContext getServletContext() {
            return null;
        }

        @Override
        public AsyncContext startAsync() throws IllegalStateException {
            return null;
        }

        @Override
        public AsyncContext startAsync(ServletRequest servletRequest, ServletResponse servletResponse)
                throws IllegalStateException {
            return null;
        }

        @Override
        public boolean isAsyncStarted() {
            return false;
        }

        @Override
        public boolean isAsyncSupported() {
            return false;
        }

        @Override
        public AsyncContext getAsyncContext() {
            return null;
        }

        @Override
        public DispatcherType getDispatcherType() {
            return null;
        }
    }

    /*public Collection<DescribedName> getGlobalVariables(@Nullable String forJobFullName) {
        var jenkins = Jenkins.get();
        StreamSupport.stream(GlobalVariable.forJob(jenkins.getItemByFullName(forJobFullName, Job.class)).spliterator(), false)
                .map(gv -> new DescribedName(gv.getName(),  ))
                .toList();
        Stapler.getCurrentRequest2().getView()
    }

    @ExportedBean
    record DescribedName(@Exported String name, @Exported String description) {
    }*/
}
