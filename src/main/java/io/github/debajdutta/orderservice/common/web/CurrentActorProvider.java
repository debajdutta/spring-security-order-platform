package io.github.debajdutta.orderservice.common.web;

/**
 * Who is making the current request, for createdBy / updatedBy.
 * Implementation: security/SecurityContextActorProvider (the authenticated username).
 * With token-based authentication, only the implementation would change (e.g. the user id from the token).
 * Services depend only on this interface, so changing how users authenticate needs no service changes.
 */
public interface CurrentActorProvider {

    String currentActor();
}
