/*
 * Copyright 2002-2016 the original author or authors.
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

package org.springframework.web.servlet.view.script;

import java.io.File;
import java.io.Reader;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.script.Invocable;
import javax.script.ScriptEngine;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ExpectedException;

import org.springframework.beans.DirectFieldAccessor;
import org.springframework.context.ApplicationContextException;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.test.MockHttpServletRequest;
import org.springframework.mock.web.test.MockHttpServletResponse;
import org.springframework.mock.web.test.MockServletContext;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.Assert.*;
import static org.mockito.BDDMockito.*;

/**
 * Unit tests for {@link ScriptTemplateView}.
 *
 * @author Sebastien Deleuze
 */
public class ScriptTemplateViewTests {

	private static final String RESOURCE_LOADER_PATH = "classpath:org/springframework/web/servlet/view/script/";

	private static final String SCRIPT_LOCATION = "org/springframework/web/servlet/view/script/nashorn/render.js";


	private ScriptTemplateView view;

	private ScriptTemplateConfigurer configurer;

	private StaticWebApplicationContext wac;

	@Rule
	public ExpectedException expectedException = ExpectedException.none();


	@Before
	public void setup() {
		this.configurer = new ScriptTemplateConfigurer();
		this.wac = new StaticWebApplicationContext();
		this.wac.getBeanFactory().registerSingleton("scriptTemplateConfigurer", this.configurer);
		this.view = new ScriptTemplateView();
	}


	@Test
	public void missingTemplate() throws Exception {
		MockServletContext servletContext = new MockServletContext();
		this.wac.setServletContext(servletContext);
		this.wac.refresh();
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script/");
		this.view.setUrl("missing.txt");
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.configurer.setRenderFunction("render");
		this.view.setApplicationContext(this.wac);
		assertFalse(this.view.checkResource(Locale.ENGLISH));
	}

	@Test
	public void missingScriptTemplateConfig() throws Exception {
		this.expectedException.expect(ApplicationContextException.class);
		this.view.setApplicationContext(new StaticApplicationContext());
		this.expectedException.expectMessage(contains("ScriptTemplateConfig"));
	}

	@Test
	public void detectScriptTemplateConfigWithEngine() {
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		this.configurer.setEngine(engine);
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");
		this.configurer.setContentType(MediaType.TEXT_PLAIN_VALUE);
		this.configurer.setCharset(Charset.forName("ISO-8859-1"));
		this.configurer.setSharedEngine(true);

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.wac);
		assertEquals(engine, accessor.getPropertyValue("engine"));
		assertEquals("Template", accessor.getPropertyValue("renderObject"));
		assertEquals("render", accessor.getPropertyValue("renderFunction"));
		assertEquals(MediaType.TEXT_PLAIN_VALUE, accessor.getPropertyValue("contentType"));
		assertEquals(Charset.forName("ISO-8859-1"), accessor.getPropertyValue("charset"));
		assertEquals(true, accessor.getPropertyValue("sharedEngine"));
	}

	@Test
	public void detectScriptTemplateConfigWithEngineName() {
		this.configurer.setEngineName("nashorn");
		this.configurer.setRenderObject("Template");
		this.configurer.setRenderFunction("render");

		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		this.view.setApplicationContext(this.wac);
		assertEquals("nashorn", accessor.getPropertyValue("engineName"));
		assertNotNull(accessor.getPropertyValue("engine"));
		assertEquals("Template", accessor.getPropertyValue("renderObject"));
		assertEquals("render", accessor.getPropertyValue("renderFunction"));
		assertEquals(MediaType.TEXT_HTML_VALUE, accessor.getPropertyValue("contentType"));
		assertEquals(Charset.forName("UTF-8"), accessor.getPropertyValue("charset"));
	}

	@Test
	public void customEngineAndRenderFunction() throws Exception {
		ScriptEngine engine = mock(InvocableScriptEngine.class);
		given(engine.get("key")).willReturn("value");
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setApplicationContext(this.wac);
		engine = this.view.getEngine();
		assertNotNull(engine);
		assertEquals("value", engine.get("key"));
		DirectFieldAccessor accessor = new DirectFieldAccessor(this.view);
		assertNull(accessor.getPropertyValue("renderObject"));
		assertEquals("render", accessor.getPropertyValue("renderFunction"));
		assertEquals(Charset.forName("UTF-8"), accessor.getPropertyValue("charset"));
	}

	@Test
	public void nonSharedEngine() throws Exception {
		int iterations = 20;
		this.view.setEngineName("nashorn");
		this.view.setRenderFunction("render");
		this.view.setSharedEngine(false);
		this.view.setApplicationContext(this.wac);
		ExecutorService executor = Executors.newFixedThreadPool(4);
		List<Future<Boolean>> results = new ArrayList<>();
		for (int i = 0; i < iterations; i++) {
			results.add(executor.submit(() -> view.getEngine() != null));
		}
		assertEquals(iterations, results.size());
		for (int i = 0; i < iterations; i++) {
			assertTrue(results.get(i).get());
		}
		executor.shutdown();
	}

	@Test
	public void nonInvocableScriptEngine() throws Exception {
		this.expectedException.expect(IllegalArgumentException.class);
		this.view.setEngine(mock(ScriptEngine.class));
		this.expectedException.expectMessage(contains("instance"));
	}

	@Test
	public void noRenderFunctionDefined() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.expectedException.expect(IllegalArgumentException.class);
		this.view.setApplicationContext(this.wac);
		this.expectedException.expectMessage(contains("renderFunction"));
	}

	@Test
	public void engineAndEngineNameBothDefined() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setEngineName("test");
		this.view.setRenderFunction("render");
		this.expectedException.expect(IllegalArgumentException.class);
		this.view.setApplicationContext(this.wac);
		this.expectedException.expectMessage(contains("'engine' or 'engineName'"));
	}

	@Test
	public void engineSetterAndNonSharedEngine() {
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setSharedEngine(false);
		this.expectedException.expect(IllegalArgumentException.class);
		this.view.setApplicationContext(this.wac);
		this.expectedException.expectMessage(contains("sharedEngine"));
	}

	@Test // SPR-14210
	public void resourceLoaderPath() throws Exception {
		MockServletContext servletContext = new MockServletContext();
		this.wac.setServletContext(servletContext);
		this.wac.refresh();
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(DispatcherServlet.WEB_APPLICATION_CONTEXT_ATTRIBUTE, this.wac);
		MockHttpServletResponse response = new MockHttpServletResponse();
		Map<String, Object> model = new HashMap<String, Object>();
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		when(engine.invokeFunction(any(), any(), any(), any())).thenReturn("foo");
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setApplicationContext(this.wac);
		this.view.setUrl("org/springframework/web/servlet/view/script/empty.txt");
		this.view.render(model, request, response);
		assertEquals("foo", response.getContentAsString());

		response = new MockHttpServletResponse();
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script/");
		this.view.setUrl("empty.txt");
		this.view.render(model, request, response);
		assertEquals("foo", response.getContentAsString());

		response = new MockHttpServletResponse();
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script");
		this.view.setUrl("empty.txt");
		this.view.render(model, request, response);
		assertEquals("foo", response.getContentAsString());
	}

	@Test // SPR-13379
	public void contentType() throws Exception {
		MockServletContext servletContext = new MockServletContext();
		this.wac.setServletContext(servletContext);
		this.wac.refresh();
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(DispatcherServlet.WEB_APPLICATION_CONTEXT_ATTRIBUTE, this.wac);
		MockHttpServletResponse response = new MockHttpServletResponse();
		Map<String, Object> model = new HashMap<String, Object>();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath("classpath:org/springframework/web/servlet/view/script/");
		this.view.setUrl("empty.txt");
		this.view.setApplicationContext(this.wac);

		this.view.render(model, request, response);
		assertEquals(MediaType.TEXT_HTML_VALUE + ";charset=" +
				Charset.forName("UTF-8"), response.getHeader(HttpHeaders.CONTENT_TYPE));

		response = new MockHttpServletResponse();
		this.view.setContentType(MediaType.TEXT_PLAIN_VALUE);
		this.view.render(model, request, response);
		assertEquals(MediaType.TEXT_PLAIN_VALUE + ";charset=" +
				Charset.forName("UTF-8"), response.getHeader(HttpHeaders.CONTENT_TYPE));

		response = new MockHttpServletResponse();
		this.view.setCharset(Charset.forName("ISO-8859-1"));
		this.view.render(model, request, response);
		assertEquals(MediaType.TEXT_PLAIN_VALUE + ";charset=" +
				Charset.forName("ISO-8859-1"), response.getHeader(HttpHeaders.CONTENT_TYPE));

	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsRelativeTraversal() throws Exception {
		String scriptDirectoryUrl = scriptDirectoryUrl();
		initViewWithResourceLoaderPath(scriptDirectoryUrl);

		// Sanity check: the traversal target does exist, one level above the configured location
		assertTrue(this.wac.getResource(scriptDirectoryUrl + "../testviews.properties").exists());
		// Templates under the configured location are still resolved
		assertNotNull(this.view.getResource("nashorn/template.html"));

		assertNull(this.view.getResource("../testviews.properties"));
		assertNull(this.view.getResource("nashorn/../../testviews.properties"));
		assertNull(this.view.getResource("/../testviews.properties"));
		assertNull(this.view.getResource("  /  /../testviews.properties"));
		assertNull(this.view.getResource(".."));
		assertNull(this.view.getResource("nashorn/../.."));
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsEncodedTraversal() throws Exception {
		String scriptDirectoryUrl = scriptDirectoryUrl();
		initViewWithResourceLoaderPath(scriptDirectoryUrl);

		// Sanity check: a file URL with an encoded traversal does reach the file above the location
		assertTrue(this.wac.getResource(scriptDirectoryUrl + "%2e%2e/testviews.properties").exists());

		assertNull(this.view.getResource("%2e%2e/testviews.properties"));
		assertNull(this.view.getResource("%2E%2E/testviews.properties"));
		assertNull(this.view.getResource("%252e%252e/testviews.properties"));
		assertNull(this.view.getResource("nashorn/%2e%2e/%2e%2e/testviews.properties"));
		assertNull(this.view.getResource("%2e%2e%2ftestviews.properties"));
		assertNull(this.view.getResource("nashorn%5c%2e%2e%5c%2e%2e%5ctestviews.properties"));
		assertNull(this.view.getResource("%2e%2e"));
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsTraversalWithServletContainerClassLoader() throws Exception {
		final URL scriptDirectory = new URL(scriptDirectoryUrl());
		initViewWithResourceLoaderPath("classpath:");
		// Resolves "../" against its root, like servlet container class loaders
		// normalizing a "/WEB-INF/classes/../..." resource path do
		this.wac.setClassLoader(new ClassLoader(null) {
			@Override
			protected URL findResource(String name) {
				try {
					URL url = new URL(scriptDirectory, name);
					return (new File(url.toURI()).exists() ? url : null);
				}
				catch (Exception ex) {
					return null;
				}
			}
		});

		// Sanity check: the class loader does expose the file above its root
		assertTrue(this.wac.getResource("classpath:../testviews.properties").exists());
		assertNotNull(this.view.getResource("nashorn/template.html"));
		assertNotNull(this.view.getResource("classpath:nashorn/template.html"));

		assertNull(this.view.getResource("../testviews.properties"));
		assertNull(this.view.getResource("nashorn/../../testviews.properties"));
		assertNull(this.view.getResource("..\\testviews.properties"));
		assertNull(this.view.getResource("nashorn\\..\\..\\testviews.properties"));
		assertNull(this.view.getResource("/../testviews.properties"));
		assertNull(this.view.getResource("classpath:../testviews.properties"));
		assertNull(this.view.getResource("%2e%2e/testviews.properties"));
	}

	@Test  // CVE-2026-22737
	public void getResourceRejectsUrlLocationsOutsideResourceLoaderPath() throws Exception {
		initViewWithResourceLoaderPath(RESOURCE_LOADER_PATH);

		String outsideFileUrl = outsideFileUrl();
		// Sanity check: the absolute URL does point to an existing file
		assertTrue(this.wac.getResource(outsideFileUrl).exists());

		assertNull(this.view.getResource(outsideFileUrl));
		assertNull(this.view.getResource("file:/etc/passwd"));
		assertNull(this.view.getResource("file:///etc/passwd"));
		assertNull(this.view.getResource(""));
		assertNull(this.view.getResource("   "));
	}

	@Test  // CVE-2026-22737
	public void getResourceResolvesUrlLocationsUnderResourceLoaderPath() throws Exception {
		String scriptDirectoryUrl = scriptDirectoryUrl();
		initViewWithResourceLoaderPath(scriptDirectoryUrl);

		assertNotNull(this.view.getResource(scriptDirectoryUrl + "nashorn/template.html"));

		assertNull(this.view.getResource(outsideFileUrl()));
		assertNull(this.view.getResource(scriptDirectoryUrl + "../testviews.properties"));
		assertNull(this.view.getResource(scriptDirectoryUrl + "nashorn/../../testviews.properties"));
		assertNull(this.view.getResource(scriptDirectoryUrl + "%2e%2e/testviews.properties"));
	}

	@Test  // CVE-2026-22737
	public void getResourceResolvesClassPathLocations() throws Exception {
		initViewWithResourceLoaderPath(RESOURCE_LOADER_PATH + "jython/");

		assertNotNull(this.view.getResource("template.html"));
		// Class path locations, e.g. "/META-INF/resources/webjars/..." scripts, are still resolved
		assertNotNull(this.view.getResource(SCRIPT_LOCATION));
		assertNotNull(this.view.getResource("/" + SCRIPT_LOCATION));
		assertNotNull(this.view.getResource("classpath:" + SCRIPT_LOCATION));
		assertNotNull(this.view.getResource("org/springframework/web/servlet/view/script//nashorn/render.js"));
		assertNotNull(this.view.getResource("/META-INF/MANIFEST.MF"));
		assertNull(this.view.getResource("org/springframework/web/servlet/view/script/nashorn/missing.js"));
	}

	@Test  // CVE-2026-22737
	public void checkResourceRejectsTraversal() throws Exception {
		initViewWithResourceLoaderPath(scriptDirectoryUrl());

		this.view.setUrl("nashorn/template.html");
		assertTrue(this.view.checkResource(Locale.ENGLISH));
		this.view.setUrl("../testviews.properties");
		assertFalse(this.view.checkResource(Locale.ENGLISH));
		this.view.setUrl("%2e%2e/testviews.properties");
		assertFalse(this.view.checkResource(Locale.ENGLISH));
	}

	@Test  // CVE-2026-22737
	public void renderRejectsTemplateOutsideResourceLoaderPath() throws Exception {
		MockServletContext servletContext = new MockServletContext();
		this.wac.setServletContext(servletContext);
		this.wac.refresh();
		MockHttpServletRequest request = new MockHttpServletRequest();
		request.setAttribute(DispatcherServlet.WEB_APPLICATION_CONTEXT_ATTRIBUTE, this.wac);
		Map<String, Object> model = new HashMap<String, Object>();
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		// Echo the template, as a template rendering it verbatim would do
		given(engine.invokeFunction(eq("render"), anyVararg())).willAnswer(invocation -> invocation.getArguments()[1]);
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(scriptDirectoryUrl());
		this.view.setApplicationContext(this.wac);

		MockHttpServletResponse response = new MockHttpServletResponse();
		this.view.setUrl("nashorn/template.html");
		this.view.render(model, request, response);
		assertThat(response.getContentAsString(), startsWith("<html>"));

		String[] urls = {"../testviews.properties", "%2e%2e/testviews.properties", outsideFileUrl()};
		for (String url : urls) {
			response = new MockHttpServletResponse();
			this.view.setUrl(url);
			try {
				this.view.render(model, request, response);
				fail("Should have thrown IllegalStateException for " + url);
			}
			catch (IllegalStateException ex) {
				assertThat(ex.getMessage(), containsString("Template resource"));
				assertThat(ex.getMessage(), containsString("not found"));
			}
			assertThat(response.getContentAsString(), not(containsString("debug.Parent")));
		}
	}

	@Test  // CVE-2026-22737
	public void loadScriptsRejectsRelativeTraversal() throws Exception {
		assertScriptRejected("../testviews.properties");
	}

	@Test  // CVE-2026-22737
	public void loadScriptsRejectsScriptOutsideResourceLoaderPath() throws Exception {
		assertScriptRejected(outsideFileUrl());
	}

	@Test  // CVE-2026-22737
	public void loadScriptsResolvesClassPathScripts() throws Exception {
		this.wac.setServletContext(new MockServletContext());
		this.wac.refresh();
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(scriptDirectoryUrl());
		this.view.setScripts("nashorn/render.js", "/" + SCRIPT_LOCATION, "classpath:" + SCRIPT_LOCATION);
		this.view.setApplicationContext(this.wac);
		verify(engine, times(3)).eval(any(Reader.class));
	}


	private void initViewWithResourceLoaderPath(String resourceLoaderPath) {
		this.wac.setServletContext(new MockServletContext());
		this.wac.refresh();
		this.view.setEngine(mock(InvocableScriptEngine.class));
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(resourceLoaderPath);
		this.view.setApplicationContext(this.wac);
	}

	private void assertScriptRejected(String script) throws Exception {
		this.wac.setServletContext(new MockServletContext());
		this.wac.refresh();
		InvocableScriptEngine engine = mock(InvocableScriptEngine.class);
		this.view.setEngine(engine);
		this.view.setRenderFunction("render");
		this.view.setResourceLoaderPath(scriptDirectoryUrl());
		this.view.setScripts("nashorn/render.js", script);
		try {
			this.view.setApplicationContext(this.wac);
			fail("Should have thrown IllegalStateException for " + script);
		}
		catch (IllegalStateException ex) {
			assertThat(ex.getMessage(), containsString("not found"));
		}
		verify(engine, times(1)).eval(any(Reader.class));
	}

	private String scriptDirectoryUrl() {
		// Derived from a known resource so that the "file:" URL points at the test resources
		// output directory rather than at the (same-named) test classes directory
		String url = getClass().getResource("/org/springframework/web/servlet/view/script/nashorn/template.html").toString();
		return url.substring(0, url.lastIndexOf("nashorn/"));
	}

	private String outsideFileUrl() {
		return getClass().getResource("/org/springframework/web/servlet/view/testviews.properties").toString();
	}


	private interface InvocableScriptEngine extends ScriptEngine, Invocable {
	}

}
