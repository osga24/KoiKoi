package koikoi.core.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import koikoi.core.repository.SurveyRepository;
import koikoi.core.survey.Survey;
import koikoi.core.survey.SurveyResponse;

public class InMemorySurveyRepository implements SurveyRepository {
    private final Map<String, Survey> store = new LinkedHashMap<>();
    private final Map<String, Map<String, SurveyResponse>> responses = new LinkedHashMap<>();

    @Override
    public Optional<Survey> findById(String eventId) {
        return Optional.ofNullable(store.get(eventId));
    }

    @Override
    public void save(Survey survey) {
        store.put(survey.getEventId(), survey);
    }

    @Override
    public void delete(String eventId) {
        store.remove(eventId);
        responses.remove(eventId);
    }

    @Override
    public List<SurveyResponse> findResponses(String eventId) {
        return List.copyOf(responses.getOrDefault(eventId, Map.of()).values());
    }

    @Override
    public int countResponses(String eventId) {
        return findResponses(eventId).size();
    }

    @Override
    public boolean hasAnswered(String eventId, String userId) {
        return responses.getOrDefault(eventId, Map.of()).containsKey(userId);
    }

    @Override
    public boolean addResponse(SurveyResponse response) {
        return responses.computeIfAbsent(response.eventId(), k -> new LinkedHashMap<>())
                .putIfAbsent(response.userId(), response) == null;
    }
}
