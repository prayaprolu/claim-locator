package com.saipranava.claimlocator.api;

/** Transport-neutral HTTP request (built from API Gateway events or the local server). */
public record ApiRequest(
    String method, String path, String body, String sourceIp, String requestId) {}
