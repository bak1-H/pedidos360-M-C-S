package com.pedidos360.usuarios.exception;

import com.pedidos360.usuarios.graph.GraphException;
import com.pedidos360.usuarios.graph.GraphNoConfiguradoException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<ErrorResponse> noEncontrado(RecursoNoEncontradoException ex) {
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ErrorResponse.de(404, "RECURSO_NO_ENCONTRADO", ex.getMessage()));
    }

    @ExceptionHandler(UsuarioDuplicadoException.class)
    public ResponseEntity<ErrorResponse> duplicado(UsuarioDuplicadoException ex) {
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ErrorResponse.de(409, "USUARIO_DUPLICADO", ex.getMessage()));
    }

    @ExceptionHandler(UsuarioNoEliminableException.class)
    public ResponseEntity<ErrorResponse> noEliminable(UsuarioNoEliminableException ex) {
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ErrorResponse.de(409, "USUARIO_NO_ELIMINABLE", ex.getMessage()));
    }

    @ExceptionHandler(UsuarioNoModificableException.class)
    public ResponseEntity<ErrorResponse> noModificable(UsuarioNoModificableException ex) {
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ErrorResponse.de(409, "USUARIO_NO_MODIFICABLE", ex.getMessage()));
    }

    @ExceptionHandler(GraphNoConfiguradoException.class)
    public ResponseEntity<ErrorResponse> graphNoConfigurado(GraphNoConfiguradoException ex) {
        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.de(503, "GRAPH_NO_CONFIGURADO", ex.getMessage()));
    }

    @ExceptionHandler(GraphException.class)
    public ResponseEntity<ErrorResponse> graphFallo(GraphException ex) {
        return ResponseEntity
                .status(HttpStatus.BAD_GATEWAY)
                .body(ErrorResponse.de(502, "GRAPH_ERROR", ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> validacion(MethodArgumentNotValidException ex) {
        Map<String, String> detalles = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            detalles.put(error.getField(), error.getDefaultMessage());
        }
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.de(400, "VALIDACION_FALLIDA",
                        "Uno o mas campos son invalidos", detalles));
    }
}
