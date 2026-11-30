package com.pedidos360.usuarios.graph;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class GeneradorPassword {

    static final int LONGITUD = 20;
    private static final String MINUSCULAS = "abcdefghijkmnopqrstuvwxyz";
    private static final String MAYUSCULAS = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String DIGITOS = "23456789";
    private static final String SIMBOLOS = "!@#$%&*?-_";
    private static final String TODOS = MINUSCULAS + MAYUSCULAS + DIGITOS + SIMBOLOS;
    private static final SecureRandom ALEATORIO = new SecureRandom();

    private GeneradorPassword() {
    }

    public static String generar() {
        List<Character> caracteres = new ArrayList<>();
        caracteres.add(uno(MINUSCULAS));
        caracteres.add(uno(MAYUSCULAS));
        caracteres.add(uno(DIGITOS));
        caracteres.add(uno(SIMBOLOS));
        while (caracteres.size() < LONGITUD) {
            caracteres.add(uno(TODOS));
        }
        Collections.shuffle(caracteres, ALEATORIO);

        StringBuilder password = new StringBuilder(LONGITUD);
        caracteres.forEach(password::append);
        return password.toString();
    }

    private static char uno(String alfabeto) {
        return alfabeto.charAt(ALEATORIO.nextInt(alfabeto.length()));
    }
}
