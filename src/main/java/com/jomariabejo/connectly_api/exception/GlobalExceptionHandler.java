package com.jomariabejo.connectly_api.exception;

import com.jomariabejo.connectly_api.dto.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(UserAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleUserAlreadyExistsException(UserAlreadyExistsException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, "User already exists", ex);
    }

    @ExceptionHandler(EmailAlreadyInUseException.class)
    public ResponseEntity<ErrorResponse> handleEmailAlreadyInUseException(EmailAlreadyInUseException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, "Email already in use", ex);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentialsException(InvalidCredentialsException ex) {
        return buildErrorResponse(HttpStatus.UNAUTHORIZED, "Invalid credentials", ex);
    }

    /**
     * Spring Security's {@code AuthenticationManager} throws {@link BadCredentialsException} when a
     * login fails. It is an expected authentication outcome, not a server fault: without this
     * handler the catch-all below claims it, logs a full stack trace as an error and answers 500.
     * Log it at warn level without the stack trace and return the standard 401 error body.
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentialsException(BadCredentialsException ex) {
        logger.warn("Authentication failed: {}", ex.getMessage());

        ErrorResponse errorResponse = new ErrorResponse(
                HttpStatus.UNAUTHORIZED.value(),
                "Invalid credentials",
                "Invalid email or password",
                System.currentTimeMillis()
        );

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(errorResponse);
    }

    @ExceptionHandler(PostNotFoundException.class)
    public ResponseEntity<ErrorResponse> handlePostNotFoundException(PostNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, "Post not found", ex);
    }

    @ExceptionHandler(CommentNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleCommentNotFoundException(CommentNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, "Comment not found", ex);
    }

    /**
     * The caller is authenticated but does not own the resource.
     *
     * <p>403, not 401: 401 means "I do not know who you are" and is answered by
     * {@code JwtAuthenticationEntryPoint} when the token is missing or invalid. Reaching here means
     * the token was fine.
     */
    @ExceptionHandler(UnauthorizedAccessException.class)
    public ResponseEntity<ErrorResponse> handleUnauthorizedAccessException(UnauthorizedAccessException ex) {
        return buildErrorResponse(HttpStatus.FORBIDDEN, "Forbidden", ex);
    }

    @ExceptionHandler(WeakPasswordException.class)
    public ResponseEntity<ErrorResponse> handleWeakPasswordException(WeakPasswordException ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, "Password too weak", ex);
    }

    @ExceptionHandler(AccountDeletionScheduledException.class)
    public ResponseEntity<ErrorResponse> handleAccountDeletionScheduledException(AccountDeletionScheduledException ex) {
        return buildErrorResponse(HttpStatus.GONE, "Account scheduled for deletion", ex);
    }

    @ExceptionHandler(AccountReactivationFailedException.class)
    public ResponseEntity<ErrorResponse> handleAccountReactivationFailedException(AccountReactivationFailedException ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, "Account reactivation failed", ex);
    }

    /**
     * Bean-validation failures on {@code @Valid @RequestBody} arguments.
     *
     * <p>This handler has to exist explicitly. {@code ExceptionHandlerExceptionResolver} runs before
     * Spring's {@code DefaultHandlerExceptionResolver}, so without it the catch-all
     * {@link #handleGenericException(Exception)} below claims {@code MethodArgumentNotValidException}
     * and every malformed request body comes back as 500 instead of 400.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
        String details = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining(", "));

        logger.warn("Validation failed: {}", details);

        ErrorResponse errorResponse = new ErrorResponse(
                HttpStatus.BAD_REQUEST.value(),
                "Validation failed",
                details,
                System.currentTimeMillis()
        );

        return ResponseEntity.badRequest().body(errorResponse);
    }

    /**
     * Exceptions Spring raises that already carry their own status — an unmatched URL
     * ({@code NoResourceFoundException} → 404), a wrong verb
     * ({@code HttpRequestMethodNotSupportedException} → 405), an unreadable or wrongly-typed body
     * ({@code HttpMessageNotReadableException} → 400), and so on.
     *
     * <p>Like the validation handler above, this must be declared explicitly: without it the
     * catch-all below claims them all and reports 500, so a simple typo in a URL looked like a
     * server fault.
     *
     * <p>The classes are listed individually rather than caught via a common supertype because
     * they share only the {@code org.springframework.web.ErrorResponse} <i>interface</i> —
     * {@code NoResourceFoundException}, for one, extends {@code ServletException} rather than
     * {@code ErrorResponseException}. The cast below is what reads the status back off them.
     */
    @ExceptionHandler({
            ErrorResponseException.class,
            NoResourceFoundException.class,
            HttpRequestMethodNotSupportedException.class,
            HttpMediaTypeNotSupportedException.class,
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ErrorResponse> handleSpringErrorResponse(Exception ex) {
        HttpStatus status = ex instanceof org.springframework.web.ErrorResponse spring
                ? HttpStatus.valueOf(spring.getStatusCode().value())
                : HttpStatus.BAD_REQUEST;

        logger.warn("{}: {}", status, ex.getMessage());
        return buildErrorResponse(status, status.getReasonPhrase(), ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
        logger.error("Unhandled exception occurred", ex);
        return buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", ex);
    }

    private ResponseEntity<ErrorResponse> buildErrorResponse(HttpStatus status, String errorTitle, Exception ex) {
        logger.error("{}: {}", errorTitle, ex.getMessage());

        ErrorResponse errorResponse = new ErrorResponse(
                status.value(),
                errorTitle,
                ex.getMessage(),
                System.currentTimeMillis()
        );

        return ResponseEntity.status(status).body(errorResponse);
    }
}
