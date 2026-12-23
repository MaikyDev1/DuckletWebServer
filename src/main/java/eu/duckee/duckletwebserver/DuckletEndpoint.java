package eu.duckee.duckletwebserver;

import eu.duckee.duckletwebserver.annotations.AnnotationMeta;
import eu.duckee.duckletwebserver.annotations.ParameterAnnotations;
import eu.duckee.duckletwebserver.annotations.http_types.HttpMethod;
import eu.duckee.duckletwebserver.exception.DuckletHandlerException;
import eu.duckee.duckletwebserver.exchange.DuckletRequest;
import eu.duckee.duckletwebserver.exchange.DuckletResponse;
import eu.duckee.duckletwebserver.security.context.AuthFailure;
import eu.duckee.duckletwebserver.security.context.AuthResult;
import eu.duckee.duckletwebserver.security.context.AuthSuccess;
import eu.duckee.duckletwebserver.utils.ConversionsUtils;
import eu.duckee.duckletwebserver.utils.Mapping;
import eu.duckee.duckletwebserver.utils.SimpleLogger;
import lombok.Getter;
import lombok.Setter;
import net.maikydev.duckycore.data.json.DuckyJson;
import net.maikydev.duckycore.data.json.objects.JsonArray;
import net.maikydev.duckycore.data.json.objects.JsonEntity;
import net.maikydev.duckycore.data.json.objects.JsonObject;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

@Getter
public class DuckletEndpoint {

    @Setter
    private Object parent;
    @Setter
    private HttpMethod httpMethod;
    @Setter
    private Mapping mapping;
    private Method method;
    @Setter
    private AccessType accessType;

    private AnnotationMeta cachedParams[];

    private final DuckletController controller;

    public DuckletEndpoint(DuckletController controller, Object parent) {
        this.controller = controller;
        this.parent = parent;
    }

    public void setMethod(Method method) {
        this.method = method;
        cacheParameters();
    }

    /**
     * Internal function that will be runed at the start of the object creation
     */
    private void cacheParameters() {
        if (method == null || method.getParameters() == null) return;
        Parameter[] params = method.getParameters();
        cachedParams = new AnnotationMeta[params.length];
        for (int i = 0; i < params.length; i++) {
            Parameter param = params[i];
            Annotation annotation = Arrays.stream(param.getAnnotations()).findFirst().orElse(null);
            ParameterAnnotations paramsAnnotation = ParameterAnnotations.getFromAnnotation(annotation);
            if (paramsAnnotation == null)
                throw new DuckletHandlerException("Under " + method.getName() + " we found some unsupported parameters! Cancelling!");
            cachedParams[i] = new AnnotationMeta(
                    paramsAnnotation, paramsAnnotation.extractValue(annotation), param.getType()
            );
        }
    }

    protected DuckletResponse execute(DuckletRequest request) throws DuckletHandlerException {
        AuthResult authResult = null;
        if (accessType != AccessType.PERMIT_ALL) {
            authResult = controller.getSecurityTrail().authenticate(request);
            switch (accessType) {
                case AUTHENTICATED_ONLY -> {
                    if (authResult instanceof AuthFailure) {
                        return controller.config.unauthorized();
                    }
                }
                case UNAUTHENTICATED_ONLY -> {
                    if (authResult instanceof AuthSuccess) {
                        return controller.config.forbidden();
                    }
                }
            }
        }
        Object[] processedParams = new Object[cachedParams.length];
        for (int i = 0; i < cachedParams.length; i++) {
            AnnotationMeta meta = cachedParams[i];
            switch (meta.type()) {
                case REQUEST -> {
                    if (meta.paramType() == DuckletRequest.class) {
                        processedParams[i] = request;
                        break;
                    }
                    processedParams[i] = null;
                }
                case AUTHENTIFICATION -> {
                    if (authResult == null)
                        authResult = controller.getSecurityTrail().authenticate(request);
                    if (authResult instanceof AuthSuccess) {
                        AuthSuccess success = ((AuthSuccess) authResult);
                        String sessionIdentityType = success.context().identity().getClass().getName();
                        if (sessionIdentityType.equalsIgnoreCase(meta.paramType().getName())) {
                            processedParams[i] = success.context().identity();
                            break;
                        } else {
                            SimpleLogger.error("Authentification type is not met on: "
                                    + method.getName() + ". You requested: " + meta.paramType().getName() + ". Session provided: "
                                    + sessionIdentityType);
                        }
                    }
                    processedParams[i] = null;
                }
                case REQUEST_BODY -> {
                    if (request.getHttpBody() == null) {
                        processedParams[i] = null;
                        break;
                    }
                    if (meta.paramType() == JsonEntity.class) {
                        processedParams[i] = DuckyJson.serialization(request.getHttpBody());
                    } else if (meta.paramType() == JsonObject.class) {
                        processedParams[i] = DuckyJson.toJsonObject(request.getHttpBody());
                    } else if (meta.paramType() == JsonArray.class) {
                        processedParams[i] = DuckyJson.toJsonArray(request.getHttpBody());
                    } else if (meta.paramType() == String.class) {
                        processedParams[i] = request.getHttpBody();
                    } else {
                        processedParams[i] = null;
                    }
                }
                case REQUEST_PARAM -> {
                    if (request.getHttpParams() == null) {
                        processedParams[i] = null;
                    } else {
                        String param = request.getHttpParams().getOrDefault(meta.value(), null);
                        processedParams[i] = ConversionsUtils.convert(meta.paramType(), param);
                    }
                }
                case REQUEST_HEADER -> {
                    if (meta.value() != null) {
                        Optional<String> header = request.getHeader(meta.value().toLowerCase(Locale.ROOT));
                        if (header.isEmpty()) {
                            processedParams[i] = null;
                        } else {
                            processedParams[i] = header.get();
                        }
                    } else {
                        processedParams[i] = null;
                    }
                }
                case REQUEST_URL_PARAM -> {
                    if (request.getTagLines() == null) {
                        processedParams[i] = null;
                    } else {
                        String param = request.getTagLines().getOrDefault(meta.value(), null);
                        processedParams[i] = ConversionsUtils.convert(meta.paramType(), param);
                    }
                }
            }
        }
        try {
            return (DuckletResponse) method.invoke(parent, processedParams);
        } catch (IllegalAccessException | InvocationTargetException e) {
            e.printStackTrace();
            throw new DuckletHandlerException("Under " + method.getName() + " we could not invoke the method. " + e.getMessage() + "! Cancelling!");
        }
    }

}

