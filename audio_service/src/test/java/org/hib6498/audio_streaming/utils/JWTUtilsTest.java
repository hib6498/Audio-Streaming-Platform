package org.hib6498.audio_streaming.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTCreator;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import org.hib6498.audio_streaming.user.UserInfoEntity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * every way a token can be wrong ends in a JWTVerificationException (which the
 * error handler turns into 401), never in a stray NumberFormatException (a 500).
 */
class JWTUtilsTest {

    private static RSAPublicKey publicKey;
    private static Algorithm algorithm;
    private static Algorithm otherKeyAlgorithm;

    private JWTUtils utils;

    @BeforeAll
    static void generateKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();/**
         * every way a token can be wrong ends in a JWTVerificationException (which the
         * error handler turns into 401), never in a stray NumberFormatException (a 500).
         */
        publicKey = (RSAPublicKey) pair.getPublic();
        algorithm = Algorithm.RSA256(publicKey, (RSAPrivateKey) pair.getPrivate());

        KeyPair other = generator.generateKeyPair();
        otherKeyAlgorithm =
                Algorithm.RSA256((RSAPublicKey) other.getPublic(), (RSAPrivateKey) other.getPrivate());
    }

    @BeforeEach
    void setUp() throws Exception {
        utils = new JWTUtils(new AuthRSAPublicKey(publicKey));
    }

    private static JWTCreator.Builder validToken() {
        return JWT.create().withSubject("User").withIssuer("a-ms").withClaim("id", "7");
    }

    @Test
    void a_valid_token_gives_the_user_id() {
        UserInfoEntity user = utils.validateTokenAndRetrieveUser(validToken().sign(algorithm));

        assertThat(user.getUserId()).isEqualTo(7L);
    }

    @Test
    void a_token_without_an_id_is_rejected_as_a_verification_failure() {
        String token =
                JWT.create().withSubject("User").withIssuer("a-ms").sign(algorithm);

        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(token))
                .isInstanceOf(JWTVerificationException.class);
    }

    @Test
    void a_token_with_a_non_numeric_id_is_rejected_as_a_verification_failure() {
        String token =
                JWT.create()
                        .withSubject("User")
                        .withIssuer("a-ms")
                        .withClaim("id", "not-a-number")
                        .sign(algorithm);

        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(token))
                .isInstanceOf(JWTVerificationException.class);
    }

    @Test
    void an_expired_token_is_reported_as_expired() {
        String token =
                validToken().withExpiresAt(Date.from(Instant.now().minusSeconds(60))).sign(algorithm);

        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(token))
                .isInstanceOf(TokenExpiredException.class);
    }

    @Test
    void a_token_signed_with_another_key_is_rejected() {
        String token = validToken().sign(otherKeyAlgorithm);

        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(token))
                .isInstanceOf(JWTVerificationException.class);
    }

    @Test
    void a_token_with_the_wrong_issuer_or_subject_is_rejected() {
        String wrongIssuer =
                JWT.create()
                        .withSubject("User")
                        .withIssuer("someone-else")
                        .withClaim("id", "7")
                        .sign(algorithm);
        String wrongSubject =
                JWT.create()
                        .withSubject("Service")
                        .withIssuer("a-ms")
                        .withClaim("id", "7")
                        .sign(algorithm);

        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(wrongIssuer))
                .isInstanceOf(JWTVerificationException.class);
        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser(wrongSubject))
                .isInstanceOf(JWTVerificationException.class);
    }

    @Test
    void garbage_is_rejected() {
        assertThatThrownBy(() -> utils.validateTokenAndRetrieveUser("not-a-jwt"))
                .isInstanceOf(JWTVerificationException.class);
    }

    @Test
    void the_token_is_read_from_a_bearer_header_only() {
        MockHttpServletRequest bearer = new MockHttpServletRequest();
        bearer.addHeader("Authorization", "Bearer abc.def.ghi");
        MockHttpServletRequest basic = new MockHttpServletRequest();
        basic.addHeader("Authorization", "Basic dXNlcjpwYXNz");

        assertThat(utils.extractJwtFromRequest(bearer)).isEqualTo("abc.def.ghi");
        assertThat(utils.extractJwtFromRequest(basic)).isNull();
        assertThat(utils.extractJwtFromRequest(new MockHttpServletRequest())).isNull();
    }
}
