package io.github.debajdutta.orderservice.common.web;

/**
 * Who is making the current request, for createdBy / updatedBy.
 * Implementation: security/SecurityContextActorProvider (the authenticated username).
 * Phase 1 used a fixed "anonymous"; later phases will return the user id from a token.
 * Services depend only on this interface, so changing how users authenticate needs no service changes.
 */
public interface CurrentActorProvider {

    String currentActor();
}
