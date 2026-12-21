/*
 * Copyright 2015 Allette Systems (Australia)
 * http://www.allette.com.au
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.pageseeder.berlioz.http;

/**
 * Collection of HTTP header constants.
 *
 * <p>The standard header fields are defined in RFC 9110 (HTTP Semantics), RFC 9111 (HTTP Caching)
 * and RFC 9112 (HTTP/1.1), which obsolete RFC 7230-7235 and RFC 2616. The ABNF in the documentation
 * of each constant follows these specifications, where {@code #rule} is a comma-separated list
 * and {@code weight} is an optional {@code ;q=} quality value.</p>
 *
 * <p>The IANA registry lists every registered field name with the specification that defines it.</p>
 *
 * @see <a href="https://www.rfc-editor.org/rfc/rfc9110">RFC 9110 - HTTP Semantics</a>
 * @see <a href="https://www.rfc-editor.org/rfc/rfc9111">RFC 9111 - HTTP Caching</a>
 * @see <a href="https://www.rfc-editor.org/rfc/rfc9112">RFC 9112 - HTTP/1.1</a>
 * @see <a href="https://www.iana.org/assignments/http-fields/">IANA - Hypertext Transfer Protocol (HTTP) Field Name Registry</a>
 * @see <a href="https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers">MDN - HTTP headers</a>
 *
 * @author Christophe Lauret
 *
 * @version 0.14.9
 * @since 0.6
 */
public final class HttpHeaders { // NO_UCD

  /**
   * Utility class.
   */
  private HttpHeaders() {
  }

  /**
   * 'Accept' request header.
   *
   * <p>ABNF:</p>
   * <pre>
   *   Accept      = #( media-range [ weight ] )
   *   media-range = ( "*&#47;*" / ( type "/" "*" ) / ( type "/" subtype ) ) parameters
   * </pre>
   * <p>Examples:</p>
   * <pre>
   *   Accept: audio/*; q=0.2, audio/basic
   *   Accept: text/plain; q=0.5, text/html, text/x-dvi; q=0.8, text/x-c
   *   Accept: text/*, text/plain, text/plain;format=flowed, *&#47;*
   *   Accept: text/*;q=0.3, text/plain;q=0.7, text/plain;format=flowed, text/plain;format=fixed;q=0.4, *&#47;*;q=0.5
   * </pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-12.5.1">RFC 9110 - 12.5.1 Accept</a>
   */
  public static final String ACCEPT = "Accept";

  /**
   * 'Accept-Charset' request header.
   *
   * <p>Most general-purpose user agents no longer send this header (RFC 9110).</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Accept-Charset = #( ( token / "*" ) [ weight ] )
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Accept-Charset: iso-8859-5, unicode-1-1;q=0.8
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-12.5.2">RFC 9110 - 12.5.2 Accept-Charset</a>
   */
  public static final String ACCEPT_CHARSET = "Accept-Charset";

  /**
   * 'Accept-Encoding' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Accept-Encoding = #( codings [ weight ] )
   *   codings         = content-coding / "identity" / "*"
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Accept-Encoding: compress, gzip
   *   Accept-Encoding:
   *   Accept-Encoding: *
   *   Accept-Encoding: compress;q=0.5, gzip;q=1.0
   *   Accept-Encoding: gzip;q=1.0, identity; q=0.5, *;q=0
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-12.5.3">RFC 9110 - 12.5.3 Accept-Encoding</a>
   */
  public static final String ACCEPT_ENCODING = "Accept-Encoding";

  /**
   * 'Accept-Language' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Accept-Language = #( language-range [ weight ] )
   *   language-range  = <language-range, see RFC 4647, Section 2.1>
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Accept-Language: da, en-gb;q=0.8, en;q=0.7
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-12.5.4">RFC 9110 - 12.5.4 Accept-Language</a>
   */
  public static final String ACCEPT_LANGUAGE = "Accept-Language";

  /**
   * 'Accept-Patch' response header.
   *
   * <p>The patch document formats the resource accepts with the {@code PATCH} method.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Accept-Patch = 1#media-type
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Accept-Patch: application/merge-patch+json, application/json-patch+json
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc5789#section-3.1">RFC 5789 - 3.1 Accept-Patch</a>
   * @since 0.14.9
   */
  public static final String ACCEPT_PATCH = "Accept-Patch";

  /**
   * 'Accept-Ranges' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Accept-Ranges     = acceptable-ranges
   *   acceptable-ranges = 1#range-unit
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Accept-Ranges: bytes
   *   Accept-Ranges: none
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-14.3">RFC 9110 - 14.3 Accept-Ranges</a>
   */
  public static final String ACCEPT_RANGES = "Accept-Ranges";

  /**
   * 'Age' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Age = delta-seconds
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Age: 60
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9111#section-5.1">RFC 9111 - 5.1 Age</a>
   */
  public static final String AGE = "Age";

  /**
   * 'Allow' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Allow = #method
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Allow: GET, HEAD, PUT
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.2.1">RFC 9110 - 10.2.1 Allow</a>
   */
  public static final String ALLOW = "Allow";

  /**
   * 'Authentication-Info' response header.
   *
   * <p>Information about a successful authentication, defined by the authentication scheme.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Authentication-Info = #auth-param
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-11.6.3">RFC 9110 - 11.6.3 Authentication-Info</a>
   * @since 0.14.9
   */
  public static final String AUTHENTICATION_INFO = "Authentication-Info";

  /**
   * 'Authorization' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Authorization = credentials
   *   credentials   = auth-scheme [ 1*SP ( token68 / #auth-param ) ]
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Authorization: Basic <base64-encoded-credentials>
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-11.6.2">RFC 9110 - 11.6.2 Authorization</a>
   */
  public static final String AUTHORIZATION = "Authorization";

  /**
   * 'Cache-Control' request and response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Cache-Control   = #cache-directive
   *   cache-directive = token [ "=" ( token / quoted-string ) ]
   * }</pre>
   * <p>Request directives: {@code max-age}, {@code max-stale}, {@code min-fresh}, {@code no-cache},
   * {@code no-store}, {@code no-transform}, {@code only-if-cached}.</p>
   * <p>Response directives: {@code max-age}, {@code must-revalidate}, {@code must-understand},
   * {@code no-cache}, {@code no-store}, {@code no-transform}, {@code private}, {@code proxy-revalidate},
   * {@code public}, {@code s-maxage}.</p>
   * <p>Examples:</p>
   * <pre>{@code
   *   Cache-Control: no-cache
   *   Cache-Control: private, max-age=3600
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9111#section-5.2">RFC 9111 - 5.2 Cache-Control</a>
   */
  public static final String CACHE_CONTROL = "Cache-Control";

  /**
   * 'Connection' request and response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Connection        = #connection-option
   *   connection-option = token
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Connection: close
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-7.6.1">RFC 9110 - 7.6.1 Connection</a>
   */
  public static final String CONNECTION = "Connection";

  /**
   * 'Content-Disposition' response header.
   *
   * <p>Whether the content is displayed {@code inline} or downloaded as an {@code attachment},
   * and the name of the file to save it as.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   content-disposition = "Content-Disposition" ":" disposition-type *( ";" disposition-parm )
   *   disposition-type    = "inline" | "attachment" | disp-ext-type
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Content-Disposition: inline
   *   Content-Disposition: attachment; filename="report.pdf"
   *   Content-Disposition: attachment; filename="resume.pdf"; filename*=UTF-8''r%C3%A9sum%C3%A9.pdf
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc6266#section-4">RFC 6266 - 4 Header Field Definition</a>
   * @since 0.14.9
   */
  public static final String CONTENT_DISPOSITION = "Content-Disposition";

  /**
   * 'Content-Encoding' representation header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Content-Encoding = #content-coding
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Content-Encoding: gzip
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.4">RFC 9110 - 8.4 Content-Encoding</a>
   */
  public static final String CONTENT_ENCODING = "Content-Encoding";

  /**
   * 'Content-Language' representation header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Content-Language = #language-tag
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Content-Language: da
   *   Content-Language: mi, en
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.5">RFC 9110 - 8.5 Content-Language</a>
   */
  public static final String CONTENT_LANGUAGE = "Content-Language";

  /**
   * 'Content-Length' representation header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Content-Length = 1*DIGIT
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Content-Length: 3495
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.6">RFC 9110 - 8.6 Content-Length</a>
   */
  public static final String CONTENT_LENGTH = "Content-Length";

  /**
   * 'Content-Location' representation header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Content-Location = absolute-URI / partial-URI
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.7">RFC 9110 - 8.7 Content-Location</a>
   */
  public static final String CONTENT_LOCATION = "Content-Location";

  /**
   * 'Content-MD5' header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Content-MD5 = <base64 of 128 bit MD5 digest as per RFC 1864>
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc7231#appendix-B">RFC 7231 - Appendix B, removal of Content-MD5</a>
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9530">RFC 9530 - Digest Fields</a>
   *
   * @deprecated Since 0.14.9; this constant will be removed in 1.0 — the header was removed from
   *             HTTP by RFC 7231 because it was inconsistently implemented. Use the
   *             {@code Content-Digest} or {@code Repr-Digest} fields of RFC 9530 instead.
   */
  @Deprecated(since = "0.14.9", forRemoval = true)
  public static final String CONTENT_MD5 = "Content-MD5";

  /**
   * 'Content-Range' representation header.
   *
   * <p>ABNF:</p>
   * <pre>
   *   Content-Range     = range-unit SP ( range-resp / unsatisfied-range )
   *   range-resp        = incl-range "/" ( complete-length / "*" )
   *   incl-range        = first-pos "-" last-pos
   *   unsatisfied-range = "*&#47;" complete-length
   *   complete-length   = 1*DIGIT
   * </pre>
   * <p>Examples:</p>
   * <pre>
   *   Content-Range: bytes 0-499/1234     ; the first 500 bytes
   *   Content-Range: bytes 500-999/1234   ; the second 500 bytes
   *   Content-Range: bytes 500-1233/1234  ; all except the first 500 bytes
   *   Content-Range: bytes 734-1233/1234  ; the last 500 bytes
   *   Content-Range: bytes 42-1233/*      ; length unknown
   *   Content-Range: bytes *&#47;1234          ; unsatisfiable range (416)
   * </pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-14.4">RFC 9110 - 14.4 Content-Range</a>
   */
  public static final String CONTENT_RANGE = "Content-Range";

  /**
   * 'Content-Security-Policy' response header.
   *
   * <p>The policy restricting the resources a page may load and the actions it may perform, which
   * mitigates cross-site scripting and clickjacking.</p>
   *
   * <p>Example:</p>
   * <pre>{@code
   *   Content-Security-Policy: default-src 'self'; script-src 'self' 'nonce-rAnd0m'; frame-ancestors 'none'
   * }</pre>
   *
   * @see org.pageseeder.berlioz.security.ContentSecurityPolicy
   * @see <a href="https://www.w3.org/TR/CSP3/#csp-header">W3C - Content Security Policy Level 3 - Content-Security-Policy</a>
   * @since 0.14.9
   */
  public static final String CONTENT_SECURITY_POLICY = "Content-Security-Policy";

  /**
   * 'Content-Security-Policy-Report-Only' response header.
   *
   * <p>A policy that is reported but not enforced, to test a policy before enforcing it with
   * {@link #CONTENT_SECURITY_POLICY}.</p>
   *
   * <p>Example:</p>
   * <pre>{@code
   *   Content-Security-Policy-Report-Only: default-src 'self'; report-to csp-endpoint
   * }</pre>
   *
   * @see org.pageseeder.berlioz.security.ContentSecurityPolicy
   * @see <a href="https://www.w3.org/TR/CSP3/#cspro-header">W3C - Content Security Policy Level 3 - Content-Security-Policy-Report-Only</a>
   * @since 0.14.9
   */
  public static final String CONTENT_SECURITY_POLICY_REPORT_ONLY = "Content-Security-Policy-Report-Only";

  /**
   * 'Content-Type' representation header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Content-Type = media-type
   *   media-type   = type "/" subtype parameters
   *   parameters   = *( OWS ";" OWS [ parameter ] )
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Content-Type: text/html; charset=utf-8
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.3">RFC 9110 - 8.3 Content-Type</a>
   */
  public static final String CONTENT_TYPE = "Content-Type";

  /**
   * 'Cookie' request header.
   *
   * <p>The cookies the user agent stores for the request URI, as name-value pairs. Its value is
   * sensitive and is redacted from logs and diagnostics.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   cookie-header = "Cookie:" OWS cookie-string OWS
   *   cookie-string = cookie-pair *( ";" SP cookie-pair )
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Cookie: SID=31d4d96e407aad42; lang=en-US
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc6265#section-5.4">RFC 6265 - 5.4 The Cookie Header</a>
   * @since 0.14.9
   */
  public static final String COOKIE = "Cookie";

  /**
   * 'Cross-Origin-Embedder-Policy' response header.
   *
   * <p>Whether the document may load cross-origin resources that do not explicitly grant it
   * permission. With {@link #CROSS_ORIGIN_OPENER_POLICY}, it makes a document cross-origin isolated.</p>
   *
   * <p>Values: {@code unsafe-none} (default), {@code require-corp}, {@code credentialless}.</p>
   * <p>Example:</p>
   * <pre>{@code
   *   Cross-Origin-Embedder-Policy: require-corp
   * }</pre>
   *
   * @see <a href="https://html.spec.whatwg.org/multipage/browsers.html#the-coep-headers">HTML Standard - The Cross-Origin-Embedder-Policy headers</a>
   * @since 0.14.9
   */
  public static final String CROSS_ORIGIN_EMBEDDER_POLICY = "Cross-Origin-Embedder-Policy";

  /**
   * 'Cross-Origin-Opener-Policy' response header.
   *
   * <p>Whether the document shares its browsing context group with cross-origin documents that it
   * opens or that open it.</p>
   *
   * <p>Values: {@code unsafe-none} (default), {@code same-origin-allow-popups}, {@code same-origin},
   * {@code noopener-allow-popups}.</p>
   * <p>Example:</p>
   * <pre>{@code
   *   Cross-Origin-Opener-Policy: same-origin
   * }</pre>
   *
   * @see <a href="https://html.spec.whatwg.org/multipage/browsers.html#the-coop-headers">HTML Standard - The Cross-Origin-Opener-Policy headers</a>
   * @since 0.14.9
   */
  public static final String CROSS_ORIGIN_OPENER_POLICY = "Cross-Origin-Opener-Policy";

  /**
   * 'Cross-Origin-Resource-Policy' response header.
   *
   * <p>The origins allowed to load the resource with a {@code no-cors} request, such as an image
   * or a script.</p>
   *
   * <p>Values: {@code same-origin}, {@code same-site}, {@code cross-origin}.</p>
   * <p>Example:</p>
   * <pre>{@code
   *   Cross-Origin-Resource-Policy: same-site
   * }</pre>
   *
   * @see <a href="https://fetch.spec.whatwg.org/#cross-origin-resource-policy-header">Fetch Standard - Cross-Origin-Resource-Policy</a>
   * @since 0.14.9
   */
  public static final String CROSS_ORIGIN_RESOURCE_POLICY = "Cross-Origin-Resource-Policy";

  /**
   * 'Date' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Date = HTTP-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Date: Tue, 15 Nov 1994 08:12:31 GMT
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-6.6.1">RFC 9110 - 6.6.1 Date</a>
   */
  public static final String DATE = "Date";

  /**
   * 'Deprecation' response header.
   *
   * <p>That the resource is deprecated, or will be from the given date, as a structured field date
   * in seconds since the epoch. See {@link #SUNSET} for when it stops responding.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Deprecation = sf-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Deprecation: @1688169599
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9745#section-2">RFC 9745 - 2 The Deprecation HTTP Response Header Field</a>
   * @since 0.14.9
   */
  public static final String DEPRECATION = "Deprecation";

  /**
   * 'ETag' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   ETag       = entity-tag
   *   entity-tag = [ weak ] opaque-tag
   *   weak       = %s"W/"
   *   opaque-tag = DQUOTE *etagc DQUOTE
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   ETag: "xyzzy"
   *   ETag: W/"xyzzy"
   *   ETag: ""
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.8.3">RFC 9110 - 8.8.3 ETag</a>
   */
  public static final String ETAG = "ETag";

  /**
   * 'Expect' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Expect      = #expectation
   *   expectation = token [ "=" ( token / quoted-string ) parameters ]
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Expect: 100-continue
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.1.1">RFC 9110 - 10.1.1 Expect</a>
   */
  public static final String EXPECT = "Expect";

  /**
   * 'Expires' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Expires = HTTP-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Expires: Thu, 01 Dec 1994 16:00:00 GMT
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9111#section-5.3">RFC 9111 - 5.3 Expires</a>
   */
  public static final String EXPIRES = "Expires";

  /**
   * 'Forwarded' request header (HTTP reverse proxy).
   *
   * <p>Augmented BNF:</p>
   * <pre>{@code
   *   Forwarded = 1#forwarded-element
   *   forwarded-element = [ forwarded-pair ] *( ";" [ forwarded-pair ] )
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Forwarded: for=192.0.2.60;proto=http;by=203.0.113.43, for="[2001:db8:cafe::17]:4711"
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc7239#section-4">RFC 7239 - 4 Forwarded HTTP Header Field</a>
   * @since 0.14.5
   */
  public static final String FORWARDED = "Forwarded";

  /**
   * 'From' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   From    = mailbox
   *   mailbox = <mailbox, see RFC 5322, Section 3.4>
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   From: spider-admin@example.org
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.1.2">RFC 9110 - 10.1.2 From</a>
   */
  public static final String FROM = "From";

  /**
   * 'Host' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Host = uri-host [ ":" port ]
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Host: www.example.org
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-7.2">RFC 9110 - 7.2 Host and :authority</a>
   */
  public static final String HOST = "Host";

  /**
   * 'If-Match' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   If-Match = "*" / #entity-tag
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   If-Match: "xyzzy"
   *   If-Match: "xyzzy", "r2d2xxxx", "c3piozzzz"
   *   If-Match: *
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-13.1.1">RFC 9110 - 13.1.1 If-Match</a>
   */
  public static final String IF_MATCH = "If-Match";

  /**
   * 'If-Modified-Since' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   If-Modified-Since = HTTP-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   If-Modified-Since: Sat, 29 Oct 1994 19:43:31 GMT
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-13.1.3">RFC 9110 - 13.1.3 If-Modified-Since</a>
   */
  public static final String IF_MODIFIED_SINCE = "If-Modified-Since";

  /**
   * 'If-None-Match' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   If-None-Match = "*" / #entity-tag
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   If-None-Match: "xyzzy"
   *   If-None-Match: W/"xyzzy"
   *   If-None-Match: "xyzzy", "r2d2xxxx", "c3piozzzz"
   *   If-None-Match: W/"xyzzy", W/"r2d2xxxx", W/"c3piozzzz"
   *   If-None-Match: *
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-13.1.2">RFC 9110 - 13.1.2 If-None-Match</a>
   */
  public static final String IF_NONE_MATCH = "If-None-Match";

  /**
   * 'If-Range' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   If-Range = entity-tag / HTTP-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   If-Range: "xyzzy"
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-13.1.5">RFC 9110 - 13.1.5 If-Range</a>
   */
  public static final String IF_RANGE = "If-Range";

  /**
   * 'If-Unmodified-Since' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   If-Unmodified-Since = HTTP-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   If-Unmodified-Since: Sat, 29 Oct 1994 19:43:31 GMT
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-13.1.4">RFC 9110 - 13.1.4 If-Unmodified-Since</a>
   */
  public static final String IF_UNMODIFIED_SINCE = "If-Unmodified-Since";

  /**
   * 'Last-Modified' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Last-Modified = HTTP-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Last-Modified: Tue, 15 Nov 1994 12:45:26 GMT
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.8.2">RFC 9110 - 8.8.2 Last-Modified</a>
   */
  public static final String LAST_MODIFIED = "Last-Modified";

  /**
   * 'Link' response header.
   *
   * <p>Typed links from the resource to other resources, such as the pages of a collection or a
   * stylesheet to preload.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Link       = #link-value
   *   link-value = "<" URI-Reference ">" *( OWS ";" OWS link-param )
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Link: <https://example.com/articles?page=2>; rel="next"
   *   Link: </style.css>; rel="preload"; as="style"
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc8288#section-3">RFC 8288 - 3 Link Serialisation in HTTP Headers</a>
   * @since 0.14.9
   */
  public static final String LINK = "Link";

  /**
   * 'Location' response header.
   *
   * <p>The value may be a relative reference, resolved against the target URI of the request.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Location = URI-reference
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Location: /People.html#tim
   *   Location: http://www.example.net/index.html
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.2.2">RFC 9110 - 10.2.2 Location</a>
   */
  public static final String LOCATION = "Location";

  /**
   * 'Max-Forwards' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Max-Forwards = 1*DIGIT
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Max-Forwards: 0
   *   Max-Forwards: 5
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-7.6.2">RFC 9110 - 7.6.2 Max-Forwards</a>
   */
  public static final String MAX_FORWARDS = "Max-Forwards";

  /**
   * 'Origin' request header.
   *
   * <p>The origin of the request: the scheme, host and port of the page that initiated it, or
   * {@code null} when the origin is hidden. Browsers send it with cross-origin requests and with
   * {@code POST} requests, so it helps protect against cross-site request forgery.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   origin              = "Origin:" OWS origin-list-or-null OWS
   *   origin-list-or-null = %x6E %x75 %x6C %x6C / origin-list
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Origin: https://example.com
   *   Origin: null
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc6454#section-7">RFC 6454 - 7 The HTTP Origin Header Field</a>
   * @see <a href="https://fetch.spec.whatwg.org/#origin-header">Fetch Standard - Origin header</a>
   * @since 0.14.9
   */
  public static final String ORIGIN = "Origin";

  /**
   * 'Permissions-Policy' response header.
   *
   * <p>The browser features, such as the camera or geolocation, that the document and the frames
   * it embeds may use, as a structured field dictionary.</p>
   *
   * <p>Example:</p>
   * <pre>{@code
   *   Permissions-Policy: geolocation=(), camera=(), fullscreen=(self)
   * }</pre>
   *
   * @see <a href="https://www.w3.org/TR/permissions-policy/#permissions-policy-http-header-field">W3C - Permissions Policy - The Permissions-Policy HTTP Header Field</a>
   * @since 0.14.9
   */
  public static final String PERMISSIONS_POLICY = "Permissions-Policy";

  /**
   * 'Pragma' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Pragma           = 1#pragma-directive
   *   pragma-directive = "no-cache" / extension-pragma
   *   extension-pragma = token [ "=" ( token / quoted-string ) ]
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Pragma: no-cache
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9111#section-5.4">RFC 9111 - 5.4 Pragma</a>
   *
   * @deprecated Since 0.14.9; this constant will be removed in 1.0 — the header is deprecated by
   *             RFC 9111 and was only defined for HTTP/1.0 caches. Use {@link #CACHE_CONTROL} instead.
   */
  @Deprecated(since = "0.14.9", forRemoval = true)
  public static final String PRAGMA = "Pragma";

  /**
   * 'Proxy-Authenticate' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Proxy-Authenticate = #challenge
   *   challenge          = auth-scheme [ 1*SP ( token68 / #auth-param ) ]
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-11.7.1">RFC 9110 - 11.7.1 Proxy-Authenticate</a>
   */
  public static final String PROXY_AUTHENTICATE = "Proxy-Authenticate";

  /**
   * 'Proxy-Authorization' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Proxy-Authorization = credentials
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-11.7.2">RFC 9110 - 11.7.2 Proxy-Authorization</a>
   */
  public static final String PROXY_AUTHORIZATION = "Proxy-Authorization";

  /**
   * 'Range' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Range            = ranges-specifier
   *   ranges-specifier = range-unit "=" range-set
   *   range-set        = 1#range-spec
   *   range-spec       = int-range / suffix-range / other-range
   *   int-range        = first-pos "-" [ last-pos ]
   *   suffix-range     = "-" suffix-length
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Range: bytes=0-499       // The first 500 bytes (byte offsets 0-499, inclusive)
   *   Range: bytes=500-999     // The second 500 bytes (byte offsets 500-999, inclusive)
   *   Range: bytes=-500        // The final 500 bytes
   *   Range: bytes=500-        // All bytes after the first 500 bytes
   *   Range: bytes=0-0,-1      // The first and last bytes only
   *
   *   Range: bytes=500-600,601-999      // legal but non canonical specifications of the...
   *   Range: bytes=500-700,601-999      // ...second 500 bytes (byte offsets 500-999, inclusive):
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-14.2">RFC 9110 - 14.2 Range</a>
   */
  public static final String RANGE = "Range";

  /**
   * 'Referer' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Referer = absolute-URI / partial-URI
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Referer: http://www.example.org/hypertext/Overview.html
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.1.3">RFC 9110 - 10.1.3 Referer</a>
   */
  public static final String REFERER = "Referer";

  /**
   * 'Referrer-Policy' response header.
   *
   * <p>How much of the URL of the document the browser sends in the {@link #REFERER} header of the
   * requests it makes.</p>
   *
   * <p>Values: {@code no-referrer}, {@code no-referrer-when-downgrade}, {@code same-origin},
   * {@code origin}, {@code strict-origin}, {@code origin-when-cross-origin},
   * {@code strict-origin-when-cross-origin} (browser default), {@code unsafe-url}.</p>
   * <p>Example:</p>
   * <pre>{@code
   *   Referrer-Policy: strict-origin-when-cross-origin
   * }</pre>
   *
   * @see <a href="https://www.w3.org/TR/referrer-policy/#referrer-policy-header">W3C - Referrer Policy - Referrer-Policy header</a>
   * @since 0.14.9
   */
  public static final String REFERRER_POLICY = "Referrer-Policy";

  /**
   * 'Retry-After' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Retry-After   = HTTP-date / delay-seconds
   *   delay-seconds = 1*DIGIT
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Retry-After: Fri, 31 Dec 1999 23:59:59 GMT
   *   Retry-After: 120                              // 2 minutes
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.2.3">RFC 9110 - 10.2.3 Retry-After</a>
   */
  public static final String RETRY_AFTER = "Retry-After";

  /**
   * 'Sec-Fetch-Dest' request header.
   *
   * <p>How the response will be used, such as a {@code document}, an {@code image} or a
   * {@code script}. Browsers set it on every request and scripts cannot change it, but any other client can send any
   * value: use it to reject unexpected requests, never to grant access.</p>
   *
   * <p>Example:</p>
   * <pre>{@code
   *   Sec-Fetch-Dest: document
   * }</pre>
   *
   * @see <a href="https://www.w3.org/TR/fetch-metadata/#sec-fetch-dest-header">W3C - Fetch Metadata Request Headers - Sec-Fetch-Dest</a>
   * @since 0.14.9
   */
  public static final String SEC_FETCH_DEST = "Sec-Fetch-Dest";

  /**
   * 'Sec-Fetch-Mode' request header.
   *
   * <p>The mode of the request: {@code cors}, {@code navigate}, {@code no-cors},
   * {@code same-origin} or {@code websocket}. Browsers set it on every request and scripts cannot change it, but any other client can send any
   * value: use it to reject unexpected requests, never to grant access.</p>
   *
   * <p>Example:</p>
   * <pre>{@code
   *   Sec-Fetch-Mode: navigate
   * }</pre>
   *
   * @see <a href="https://www.w3.org/TR/fetch-metadata/#sec-fetch-mode-header">W3C - Fetch Metadata Request Headers - Sec-Fetch-Mode</a>
   * @since 0.14.9
   */
  public static final String SEC_FETCH_MODE = "Sec-Fetch-Mode";

  /**
   * 'Sec-Fetch-Site' request header.
   *
   * <p>The relationship between the origin of the request and the target: {@code same-origin},
   * {@code same-site}, {@code cross-site}, or {@code none} when the user initiated it, for
   * example by typing the URL. Browsers set it on every request and scripts cannot change it, but any other client can send any
   * value: use it to reject unexpected requests, never to grant access.</p>
   *
   * <p>Example:</p>
   * <pre>{@code
   *   Sec-Fetch-Site: same-origin
   * }</pre>
   *
   * @see <a href="https://www.w3.org/TR/fetch-metadata/#sec-fetch-site-header">W3C - Fetch Metadata Request Headers - Sec-Fetch-Site</a>
   * @since 0.14.9
   */
  public static final String SEC_FETCH_SITE = "Sec-Fetch-Site";

  /**
   * 'Server' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Server = product *( RWS ( product / comment ) )
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Server: CERN/3.0 libwww/2.17
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.2.4">RFC 9110 - 10.2.4 Server</a>
   */
  public static final String SERVER = "Server";

  /**
   * 'Server-Timing' response header.
   *
   * @see <a href="https://www.w3.org/TR/server-timing/">W3 Server-Timing</a>
   */
  public static final String SERVER_TIMING = "Server-Timing";

  /**
   * 'Set-Cookie' response header.
   *
   * <p>A cookie for the user agent to store. A response may contain several {@code Set-Cookie}
   * headers, which must not be combined into one. Its value is sensitive and is redacted from logs
   * and diagnostics.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   set-cookie-header = "Set-Cookie:" SP set-cookie-string
   *   set-cookie-string = cookie-pair *( ";" SP cookie-av )
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Set-Cookie: SID=31d4d96e407aad42; Path=/; Secure; HttpOnly
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc6265#section-4.1">RFC 6265 - 4.1 Set-Cookie</a>
   * @since 0.14.9
   */
  public static final String SET_COOKIE = "Set-Cookie";

  /**
   * 'Strict-Transport-Security' response header.
   *
   * <p>That the browser must only connect to the host over HTTPS, for {@code max-age} seconds.
   * Browsers ignore it on responses sent over HTTP.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Strict-Transport-Security = "Strict-Transport-Security" ":" [ directive ] *( ";" [ directive ] )
   *   directive                 = directive-name [ "=" directive-value ]
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Strict-Transport-Security: max-age=31536000; includeSubDomains
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc6797#section-6.1">RFC 6797 - 6.1 Strict-Transport-Security HTTP Response Header Field</a>
   * @since 0.14.9
   */
  public static final String STRICT_TRANSPORT_SECURITY = "Strict-Transport-Security";

  /**
   * 'Sunset' response header.
   *
   * <p>When the resource is expected to stop responding. See {@link #DEPRECATION}.</p>
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Sunset = HTTP-date
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Sunset: Thu, 31 Dec 2026 23:59:59 GMT
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc8594#section-3">RFC 8594 - 3 The Sunset HTTP Response Header Field</a>
   * @since 0.14.9
   */
  public static final String SUNSET = "Sunset";

  /**
   * 'TE' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   TE        = #t-codings
   *   t-codings = "trailers" / ( transfer-coding [ weight ] )
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   TE: deflate
   *   TE:
   *   TE: trailers, deflate;q=0.5
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.1.4">RFC 9110 - 10.1.4 TE</a>
   */
  public static final String TE = "TE";

  /**
   * 'Trailer' request and response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Trailer = #field-name
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-6.6.2">RFC 9110 - 6.6.2 Trailer</a>
   */
  public static final String TRAILER = "Trailer";

  /**
   * 'Transfer-Encoding' request and response header (HTTP/1.1 only).
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Transfer-Encoding = #transfer-coding
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Transfer-Encoding: gzip, chunked
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9112#section-6.1">RFC 9112 - 6.1 Transfer-Encoding</a>
   */
  public static final String TRANSFER_ENCODING = "Transfer-Encoding";

  /**
   * 'Upgrade' request and response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Upgrade  = #protocol
   *   protocol = protocol-name [ "/" protocol-version ]
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   Upgrade: websocket
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-7.8">RFC 9110 - 7.8 Upgrade</a>
   */
  public static final String UPGRADE = "Upgrade";

  /**
   * 'User-Agent' request header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   User-Agent = product *( RWS ( product / comment ) )
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   User-Agent: CERN-LineMode/2.15 libwww/2.17b3
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-10.1.5">RFC 9110 - 10.1.5 User-Agent</a>
   */
  public static final String USER_AGENT = "User-Agent";

  /**
   * 'Vary' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Vary = #( "*" / field-name )
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Vary: Accept-Encoding
   *   Vary: *
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-12.5.5">RFC 9110 - 12.5.5 Vary</a>
   */
  public static final String VARY = "Vary";

  /**
   * 'Via' request and response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   Via               = #( received-protocol RWS received-by [ RWS comment ] )
   *   received-protocol = [ protocol-name "/" ] protocol-version
   *   received-by       = pseudonym [ ":" port ]
   *   pseudonym         = token
   * }</pre>
   * <p>Examples:</p>
   * <pre>{@code
   *   Via: 1.0 fred, 1.1 p.example.net
   *   Via: 1.0 ricky, 1.1 ethel, 1.1 fred, 1.0 lucy
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-7.6.3">RFC 9110 - 7.6.3 Via</a>
   */
  public static final String VIA = "Via";

  /**
   * 'Warning' response header.
   *
   * <p>ABNF (RFC 7234):</p>
   * <pre>{@code
   *   Warning       = 1#warning-value
   *   warning-value = warn-code SP warn-agent SP warn-text [ SP warn-date ]
   *   warn-code     = 3DIGIT
   *   warn-agent    = ( uri-host [ ":" port ] ) / pseudonym
   *   warn-text     = quoted-string
   *   warn-date     = DQUOTE HTTP-date DQUOTE
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9111#section-5.5">RFC 9111 - 5.5 Warning</a>
   *
   * @deprecated Since 0.14.9; this constant will be removed in 1.0 — the header is obsoleted by
   *             RFC 9111 as it was not widely generated or presented to users.
   */
  @Deprecated(since = "0.14.9", forRemoval = true)
  public static final String WARNING = "Warning";

  /**
   * 'WWW-Authenticate' response header.
   *
   * <p>ABNF:</p>
   * <pre>{@code
   *   WWW-Authenticate = #challenge
   *   challenge        = auth-scheme [ 1*SP ( token68 / #auth-param ) ]
   * }</pre>
   * <p>Example:</p>
   * <pre>{@code
   *   WWW-Authenticate: Basic realm="simple", charset="UTF-8"
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-11.6.1">RFC 9110 - 11.6.1 WWW-Authenticate</a>
   */
  public static final String WWW_AUTHENTICATE = "WWW-Authenticate";

  /**
   * 'X-Content-Type-Options' response header.
   *
   * <p>With {@code nosniff}, the browser uses the {@link #CONTENT_TYPE} of the response instead of
   * guessing it from the content, and blocks scripts and stylesheets with the wrong type.</p>
   *
   * <p>Example:</p>
   * <pre>{@code
   *   X-Content-Type-Options: nosniff
   * }</pre>
   *
   * @see <a href="https://fetch.spec.whatwg.org/#x-content-type-options-header">Fetch Standard - X-Content-Type-Options</a>
   * @since 0.14.9
   */
  public static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";

  /**
   * 'X-Forwarded-By' request header (HTTP reverse proxy, non-standard).
   *
   * <p>Common reverse proxies and load balancers do not send this header. It is mostly set by
   * Tomcat's {@code RemoteIpValve} and {@code RemoteIpFilter}: after processing
   * {@code X-Forwarded-For}, they list the trusted proxies the request went through in this header,
   * the default name of their {@code proxiesHeader} setting.</p>
   *
   * <p>Example:</p>
   * <pre>
   *   X-Forwarded-By: 192.0.2.10, 192.0.2.11
   * </pre>
   *
   * <p>The standard {@link #FORWARDED} header has a related {@code by} parameter, which identifies
   * the interface of the proxy that received the request.</p>
   *
   * @see <a href="https://tomcat.apache.org/tomcat-9.0-doc/config/valve.html#Remote_IP_Valve">Tomcat - Remote IP Valve</a>
   * @see <a href="https://www.rfc-editor.org/rfc/rfc7239#section-5.1">RFC 7239 - 5.1 Forwarded By</a>
   */
  public static final String X_FORWARDED_BY = "X-Forwarded-By";

  /**
   * 'X-Forwarded-For' request header (HTTP reverse proxy, non-standard).
   *
   * <p>The address of the client, followed by the address of each proxy the request went
   * through, except the last one, whose address is the remote address of the connection. Each
   * proxy appends to the list, so every value but the last one can be set by the client: only
   * trust the addresses added by proxies under your control.</p>
   *
   * <p>Syntax:</p>
   * <pre>
   *   X-Forwarded-For: &lt;client&gt;, &lt;proxy1&gt;, &lt;proxy2&gt;
   * </pre>
   * <p>Examples:</p>
   * <pre>
   *   X-Forwarded-For: 203.0.113.195
   *   X-Forwarded-For: 203.0.113.195, 198.51.100.178
   *   X-Forwarded-For: 2001:db8:85a3:8d3:1319:8a2e:370:7348
   * </pre>
   *
   * <p>The standard {@link #FORWARDED} header carries the same information in its {@code for}
   * parameter.</p>
   *
   * @see <a href="https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/X-Forwarded-For">MDN - X-Forwarded-For</a>
   * @see <a href="https://www.rfc-editor.org/rfc/rfc7239#section-5.2">RFC 7239 - 5.2 Forwarded For</a>
   */
  public static final String X_FORWARDED_FOR = "X-Forwarded-For";

  /**
   * 'X-Forwarded-Host' request header (HTTP reverse proxy, non-standard).
   *
   * <p>The original {@code Host} requested by the client, before the proxy changed it. It is an
   * ordinary request header that any client can send: Berlioz only uses it when
   * {@code berlioz.redirect.trust-forwarded-headers} is enabled.</p>
   *
   * <p>Syntax:</p>
   * <pre>
   *   X-Forwarded-Host: &lt;host&gt;[:&lt;port&gt;]
   * </pre>
   * <p>Examples:</p>
   * <pre>
   *   X-Forwarded-Host: example.com
   *   X-Forwarded-Host: example.com:8443
   * </pre>
   *
   * <p>The standard {@link #FORWARDED} header carries the same information in its {@code host}
   * parameter.</p>
   *
   * @see <a href="https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/X-Forwarded-Host">MDN - X-Forwarded-Host</a>
   * @see <a href="https://www.rfc-editor.org/rfc/rfc7239#section-5.3">RFC 7239 - 5.3 Forwarded Host</a>
   */
  public static final String X_FORWARDED_HOST = "X-Forwarded-Host";

  /**
   * 'X-Forwarded-Proto' request header (HTTP reverse proxy, non-standard).
   *
   * <p>The scheme the client used to connect to the proxy, typically {@code https} when the proxy
   * terminates TLS. It is an ordinary request header that any client can send: Berlioz only uses
   * it when {@code berlioz.redirect.trust-forwarded-headers} is enabled.</p>
   *
   * <p>Syntax:</p>
   * <pre>
   *   X-Forwarded-Proto: &lt;scheme&gt;
   * </pre>
   * <p>Example:</p>
   * <pre>
   *   X-Forwarded-Proto: https
   * </pre>
   *
   * <p>The standard {@link #FORWARDED} header carries the same information in its {@code proto}
   * parameter.</p>
   *
   * @see <a href="https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/X-Forwarded-Proto">MDN - X-Forwarded-Proto</a>
   * @see <a href="https://www.rfc-editor.org/rfc/rfc7239#section-5.4">RFC 7239 - 5.4 Forwarded Proto</a>
   */
  public static final String X_FORWARDED_PROTO = "X-Forwarded-Proto";

  /**
   * 'X-Frame-Options' response header.
   *
   * <p>Whether the document may be displayed in a frame, to protect against clickjacking. The
   * {@code frame-ancestors} directive of {@link #CONTENT_SECURITY_POLICY} supersedes it; it is still
   * sent for browsers that do not support that directive.</p>
   *
   * <p>Values: {@code DENY}, {@code SAMEORIGIN}.</p>
   * <p>Example:</p>
   * <pre>{@code
   *   X-Frame-Options: DENY
   * }</pre>
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc7034#section-2">RFC 7034 - 2 X-Frame-Options Header</a>
   * @see <a href="https://html.spec.whatwg.org/multipage/document-lifecycle.html#the-x-frame-options-header">HTML Standard - The X-Frame-Options header</a>
   * @since 0.14.9
   */
  public static final String X_FRAME_OPTIONS = "X-Frame-Options";

  /**
   * 'X-Real-IP' request header (HTTP reverse proxy, non-standard).
   *
   * <p>The address of the client as seen by the proxy, commonly set by nginx.</p>
   *
   * <p>Example:</p>
   * <pre>
   *   X-Real-IP: 203.0.113.10
   * </pre>
   *
   * @since 0.14.5
   */
  public static final String X_REAL_IP = "X-Real-IP";
}
