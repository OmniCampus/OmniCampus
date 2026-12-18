package pt.ua.tqs.omnicampus.controller;

import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import pt.ua.tqs.omnicampus.domain.BusinessRuleViolationException;
import pt.ua.tqs.omnicampus.domain.EmailAlreadyInUseException;
import pt.ua.tqs.omnicampus.domain.EmailDomainNotAllowedException;
import pt.ua.tqs.omnicampus.domain.InvalidCredentialsException;
import pt.ua.tqs.omnicampus.domain.InvalidRequestException;
import pt.ua.tqs.omnicampus.domain.OfferAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.ReservationAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.ResourceNotFoundException;
import pt.ua.tqs.omnicampus.domain.RideAccessDeniedException;
import pt.ua.tqs.omnicampus.domain.TerminalFullException;
import pt.ua.tqs.omnicampus.domain.TerminalNameInUseException;
import pt.ua.tqs.omnicampus.domain.TerminalNotEmptyException;
import pt.ua.tqs.omnicampus.domain.TerminalNotFoundException;
import pt.ua.tqs.omnicampus.policy.domain.InvalidRuleValueException;
import pt.ua.tqs.omnicampus.domain.TicketAccessDeniedException;
import pt.ua.tqs.omnicampus.payments.application.PaymentCardRefusedException;
import pt.ua.tqs.omnicampus.payments.domain.FineAccessDeniedException;
import pt.ua.tqs.omnicampus.payments.domain.PaymentGatewayUnavailableException;
import pt.ua.tqs.omnicampus.plans.domain.PlanAccessDeniedException;
import pt.ua.tqs.omnicampus.plans.domain.WaitingRequestAccessDeniedException;
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatus(ResponseStatusException exception) {
        return problem(exception.getStatusCode(), exception.getReason());
    }

    @ExceptionHandler(EmailAlreadyInUseException.class)
    public ResponseEntity<ProblemDetail> handleEmailAlreadyInUse(EmailAlreadyInUseException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(EmailDomainNotAllowedException.class)
    public ResponseEntity<ProblemDetail> handleEmailDomainNotAllowed(EmailDomainNotAllowedException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ProblemDetail> handleInvalidRequest(InvalidRequestException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<ProblemDetail> handleBusinessRule(BusinessRuleViolationException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage());
    }

    /** BR-33: a rule change with an invalid value is a 400, not a broken rule. */
    @ExceptionHandler(InvalidRuleValueException.class)
    public ResponseEntity<ProblemDetail> handleInvalidRuleValue(InvalidRuleValueException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** A full terminal also names the nearest terminals with a free dock (SCRUM-47). */
    @ExceptionHandler(TerminalFullException.class)
    public ResponseEntity<ProblemDetail> handleTerminalFull(TerminalFullException exception) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        body.setProperty("nearestTerminals", exception.getNearest());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler(RideAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleRideAccessDenied(RideAccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(FineAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleFineAccessDenied(FineAccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(PlanAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handlePlanAccessDenied(PlanAccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(WaitingRequestAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleWaitingRequestAccessDenied(WaitingRequestAccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    /** The fine is still unpaid and can be paid again once the gateway answers (SCRUM-61). */
    @ExceptionHandler(PaymentGatewayUnavailableException.class)
    public ResponseEntity<ProblemDetail> handlePaymentGatewayUnavailable(PaymentGatewayUnavailableException exception) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    /** A card the gateway refuses (invalid or declined) is a bad request; an outage of the gateway is a 503. */
    @ExceptionHandler(PaymentCardRefusedException.class)
    public ResponseEntity<ProblemDetail> handlePaymentCardRefused(PaymentCardRefusedException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(TicketAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleTicketAccessDenied(TicketAccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleNotFound(ResourceNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    /** RFC 7235: every 401 names its authentication scheme, as the security entry point does. */
    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ProblemDetail> handleInvalidCredentials(InvalidCredentialsException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
            .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage()));
    }

    @ExceptionHandler(ReservationAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleReservationAccessDenied(ReservationAccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(OfferAccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleOfferAccessDenied(OfferAccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(TerminalNameInUseException.class)
    public ResponseEntity<ProblemDetail> handleTerminalNameInUse(TerminalNameInUseException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(TerminalNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleTerminalNotFound(TerminalNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(TerminalNotEmptyException.class)
    public ResponseEntity<ProblemDetail> handleTerminalNotEmpty(TerminalNotEmptyException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage());
    }

    /** Names each invalid field, so the SPA can show it instead of a bare 400. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
        MethodArgumentNotValidException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request
    ) {
        ProblemDetail body = exception.getBody();
        body.setDetail(exception.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + ": " + error.getDefaultMessage())
            .sorted()
            .collect(Collectors.joining("; ")));
        return handleExceptionInternal(exception, body, headers, status, request);
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatusCode status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
