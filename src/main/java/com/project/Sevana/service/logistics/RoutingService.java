package com.project.Sevana.service.logistics;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import com.project.Sevana.DTO.logistics.RoutePointDTO;

@Service
public class RoutingService {

    @Value("${routing.osrm.url:https://router.project-osrm.org}")
    private String osrmBaseUrl;

    private final RestTemplate restTemplate = new RestTemplate();

    private HttpEntity<String> buildRequestEntity() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("User-Agent", "SevanaApp/1.0");
        return new HttpEntity<>(headers);
    }

    public double[][] getDurationMatrix(List<RoutePointDTO> points) {
        if (points.size() < 2) {
            return new double[0][0];
        }

        String url = osrmBaseUrl + "/table/v1/driving/" + toCoordinateString(points) + "?annotations=duration";
        ResponseEntity<Map> response;
        try {
            response = restTemplate.exchange(url, HttpMethod.GET, buildRequestEntity(), Map.class);
        } catch (RestClientException exception) {
            throw new IllegalStateException("Road routing service is unavailable right now. Try again in a moment.", exception);
        }

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new IllegalStateException("Unable to calculate route matrix right now");
        }

        Object durationsObject = response.getBody().get("durations");
        if (!(durationsObject instanceof List<?> durationRows)) {
            throw new IllegalStateException("Routing matrix response was missing durations");
        }

        double[][] matrix = new double[durationRows.size()][durationRows.size()];
        for (int row = 0; row < durationRows.size(); row++) {
            List<?> values = (List<?>) durationRows.get(row);
            for (int column = 0; column < values.size(); column++) {
                Object value = values.get(column);
                matrix[row][column] = value instanceof Number ? ((Number) value).doubleValue() : Double.POSITIVE_INFINITY;
            }
        }
        return matrix;
    }

    public RouteResult getRoadRoute(List<RoutePointDTO> points) {
        if (points.size() < 2) {
            throw new IllegalArgumentException("At least two route points are required");
        }

        String url = osrmBaseUrl + "/route/v1/driving/" + toCoordinateString(points) + "?overview=full&geometries=geojson&steps=false";
        ResponseEntity<Map> response;
        try {
            response = restTemplate.exchange(url, HttpMethod.GET, buildRequestEntity(), Map.class);
        } catch (RestClientException exception) {
            throw new IllegalStateException("Road routing service is unavailable right now. Try again in a moment.", exception);
        }

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new IllegalStateException("Unable to calculate the road route right now");
        }

        Object routesObject = response.getBody().get("routes");
        if (!(routesObject instanceof List<?> routes) || routes.isEmpty()) {
            throw new IllegalStateException("Routing response did not include a route");
        }

        Map<?, ?> route = (Map<?, ?>) routes.get(0);
        double distanceMeters = route.get("distance") instanceof Number number ? number.doubleValue() : 0d;
        double durationSeconds = route.get("duration") instanceof Number number ? number.doubleValue() : 0d;

        List<RoutePointDTO> path = new ArrayList<>();
        Map<?, ?> geometry = (Map<?, ?>) route.get("geometry");
        if (geometry != null && geometry.get("coordinates") instanceof List<?> coordinates) {
            for (Object coordinate : coordinates) {
                List<?> pair = (List<?>) coordinate;
                double longitude = ((Number) pair.get(0)).doubleValue();
                double latitude = ((Number) pair.get(1)).doubleValue();
                path.add(new RoutePointDTO(latitude, longitude));
            }
        }

        return new RouteResult(distanceMeters, durationSeconds, path);
    }

    private String toCoordinateString(List<RoutePointDTO> points) {
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < points.size(); index++) {
            RoutePointDTO point = points.get(index);
            if (index > 0) {
                builder.append(";");
            }
            builder.append(point.getLongitude()).append(",").append(point.getLatitude());
        }
        return builder.toString();
    }

    public record RouteResult(double distanceMeters, double durationSeconds, List<RoutePointDTO> path) {}
}
