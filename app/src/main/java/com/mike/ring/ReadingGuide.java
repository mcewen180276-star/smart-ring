package com.mike.ring;

import java.util.*;

/** Educational descriptions only. Never classifies a reading as healthy or unhealthy. */
final class ReadingGuide {
    static final String HEART="https://www.bhf.org.uk/informationsupport/heart-matters-magazine/medical/ask-the-experts/heart-rate-exercise";
    static final String OXYGEN="https://www.fda.gov/consumers/consumer-updates/pulse-oximeter-basics";
    static final String HRV="https://my.clevelandclinic.org/health/diseases/21773-heart-rate-variability-hrv";
    static final String STRESS="https://www.nhsinform.scot/mind-to-mind/handling-stress/how-to-relieve-stress";
    static final String TEMP="https://www.nhs.uk/symptoms/fever-in-adults/";
    static final String ACTIVITY="https://www.nhs.uk/live-well/exercise/physical-activity-guidelines-for-adults-aged-19-to-64/";
    static final String SLEEP="https://www.nhsinform.scot/illnesses-and-conditions/mental-health/insomnia";
    static final String STAGES="https://www.nhlbi.nih.gov/health/sleep/stages-of-sleep";
    static final String DEVICE="https://pmc.ncbi.nlm.nih.gov/articles/PMC5940440/";
    static final String URGENT="https://www.nhsinform.scot/illnesses-and-conditions/lungs-and-airways/shortness-of-breath";
    static final String SAFETY="Use this app for personal wellness trends, not diagnosis or treatment. A reassuring number does not rule out illness. If you have persistent unexplained changes or symptoms, contact your GP; for urgent non-emergency advice in Scotland, call NHS 24 on 111. Call 999 for severe breathing difficulty or central chest pain that does not go away. Do not wait for another ring reading.";
    static final String STAGE_LIMIT="The ring estimates sleep stages from sensors; it does not measure the brain activity used in a clinical sleep study. There is no universal stage-percentage target to chase.";
    static final class Entry {
        final String title,meaning,reference,trend,action,limit,source,link;
        Entry(String a,String b,String c,String d,String e,String f,String g,String h){
            title=a;meaning=b;reference=c;trend=d;action=e;limit=f;source=g;link=h;
        }
    }
    private static final Map<String,Entry> ENTRIES=new LinkedHashMap<>();
    private static void add(String key,String title,String meaning,String reference,String trend,String action,String limit,String source,String link){
        ENTRIES.put(key,new Entry(title,meaning,reference,trend,action,limit,source,link));
    }
    static {
        add("heart","Heart rate (BPM)",
            "How many times your heart beats per minute. Activity, sleep, emotions and recovery can change it.",
            "For most adults, a resting pulse is around 60–100 bpm; people who are very fit may have a lower resting pulse. Exercise values are different. This is general context, not a ring-specific target.",
            "Compare relaxed readings at a similar time of day and similar exercise sessions separately. A mixed daily average is not your resting heart rate.",
            "Wear the ring snugly; sit quietly for several minutes before checking a resting pulse. If a change is persistent or worrying, discuss it with a clinician.",
            "Movement and poor contact may affect the optical reading. The ring does not diagnose heart rhythm problems.",
            "British Heart Foundation · Heart rate and exercise",HEART);
        add("oxygen","Blood oxygen (SpO₂)",
            "An estimate of the percentage of haemoglobin carrying oxygen. Stored ring history shows the low value within each recorded hourly slot; live and imported readings can be spot measurements.",
            "Clinical pulse oximetry is commonly around 95–100% in healthy people, but individual circumstances differ. This is not a validated threshold for this consumer ring.",
            "Compare repeated readings made in similar conditions. A low hourly summary is not necessarily a sustained low level, and the average of hourly lows is not an ordinary spot average.",
            "If an unexpected reading occurs, sit still with warm hands and a snug ring. If it repeats, get appropriate medical advice or confirmation with a medical device. Do not delay care if you feel unwell.",
            "Cold hands, movement, circulation, fit and skin pigmentation can affect optical estimates. The ring is not a medical pulse oximeter.",
            "FDA · Pulse oximeter basics",OXYGEN);
        add("oxygen_max","Blood oxygen (hourly high)",
            "The highest oxygen estimate the ring reports for an hourly history slot, not a continuous recording.",
            "See the blood oxygen guide for general clinical context. A highest reported value cannot establish whether oxygen stayed at that level.",
            "Look at hourly lows and highs separately and over similar periods. A high value does not rule out other low readings.",
            "For a spot check, sit still with warm hands. Seek appropriate confirmation or medical advice for repeated unexpected results or symptoms.",
            "Consumer optical estimates are affected by measurement conditions. Do not use these summaries to decide whether treatment is needed.",
            "FDA · Pulse oximeter basics",OXYGEN);
        add("hrv","Heart rate variability (HRV proxy)",
            "HRV describes variation in the timing between heartbeats. The ring field here is a variability index, not verified milliseconds or a validated HRV algorithm.",
            "There is no established normal range for this ring index. Clinical HRV depends on how and when it was measured.",
            "Use the same device, source and circumstances; compare your usual pattern over several days rather than another person's number. A higher value is not automatically better.",
            "Consider sleep, workload, recovery and how you feel. Give yourself time to recover after demanding sessions; do not change treatment based on this index.",
            "The scale and exact calculation are not confirmed. It cannot determine readiness, diagnose illness or be compared directly with another device's HRV in milliseconds.",
            "Cleveland Clinic · Heart rate variability",HRV);
        add("stress","Stress index",
            "A manufacturer-generated estimate, potentially related to physiological signals. The ring's exact calculation is not verified.",
            "No validated good/bad cutoffs are available for this ring index.",
            "Compare similar times and conditions; activity, rest, measurement quality and many other factors can influence sensor signals.",
            "Notice how you actually feel. A break, comfortable breathing, relaxation or a walk may help if you're feeling stressed.",
            "It does not directly measure emotions, anxiety or cortisol. A low score does not establish that you are well.",
            "NHS inform · Ways to relieve stress",STRESS);
        add("temperature","Skin temperature",
            "The temperature reported by the sensor at your finger, not your internal body temperature.",
            "No confirmed normal range for this ring's skin temperature. Clinical body temperature or fever ranges cannot be applied directly.",
            "Compare readings at similar times and in similar room conditions. Sleep, room temperature and circulation can influence skin temperature.",
            "If you feel feverish or unwell, use a suitable thermometer and seek advice as appropriate.",
            "Fit and surroundings affect readings. This is not a fever detector.",
            "NHS · Fever in adults",TEMP);
        add("steps","Steps",
            "An estimate of your walking and other step-like movement accumulated over the day.",
            "UK adult guidance encourages movement and less sitting, with activity goals based on duration and intensity rather than a compulsory step count.",
            "Compare similar days with similar recording coverage. A missing sync or unrecorded period is not zero activity.",
            "Include enjoyable movement that suits your health and workload. Classes such as cycling, strength and yoga may involve few steps despite meaningful activity.",
            "Hand movement can be mistaken for steps, and some activities may be undercounted.",
            "NHS · Physical activity guidelines",ACTIVITY);
        add("distance","Distance",
            "An estimated distance recorded by the ring or imported source, shown in metres on graphs.",
            "There is no universally correct daily distance; choose activity appropriate to your circumstances.",
            "Compare like-for-like days and recording coverage, not a short partial day against a full day.",
            "For a specific route, use a known route length or suitable GPS device when accuracy matters.",
            "The ring's distance estimate is not a verified GPS track or a direct measure of effort.",
            "NHS · Physical activity guidelines",ACTIVITY);
        add("sleep","Actual sleep",
            "The app sums the reported light, deep and REM sleep stages for a ring sleep record; other sources may calculate sleep differently.",
            "Most adults need roughly 7–9 hours of sleep, but individual needs and daytime functioning also matter.",
            "Look at your pattern over several weeks and how rested you feel. Different night schedules or missing records can change the average.",
            "Keep a reasonably consistent sleep routine, allow time for sleep, and limit caffeine later in the day. If ongoing poor sleep affects daily life, speak to your GP.",
            "This is the device's estimate of time asleep, not a clinical measurement. Quiet wakefulness can be misclassified.",
            "NHS inform · Insomnia and sleep needs",SLEEP);
        add("recorded","Recorded sleep",
            "The reported time window of a sleep record, including possible awake or uncertain time. It differs from estimated time actually asleep.",
            "Compare recorded duration with actual sleep rather than treating both as the same measurement.",
            "A gap between the two may reflect awake time, incomplete stage information or the device's scoring method.",
            "Consider whether the recorded window matches your bedtime and waking time. If you feel persistently unrefreshed, explore this with your GP.",
            "The ring can miss wakefulness or sleep; recorded duration is not a guaranteed time-in-bed measurement.",
            "NHS inform · Insomnia and sleep needs",SLEEP);
        add("light","Light sleep",
            "An estimated amount of lighter non-REM sleep, including the transition into sleep and a more established light stage.",
            "Light sleep is a normal part of sleep. Its duration varies with age and across nights.",
            "Look at total sleep and how you feel instead of interpreting one light-sleep percentage in isolation.",
            "Allow a regular sleep schedule and a comfortable sleep environment. There is no need to try to eliminate light sleep.",
            STAGE_LIMIT,"NIH · Sleep phases and stages",STAGES);
        add("deep","Deep sleep",
            "An estimate of deeper non-REM sleep, also called slow-wave sleep in clinical sleep studies.",
            "Deep sleep is generally more prominent earlier in the night and changes with age. More is not always better.",
            "Compare longer patterns using the same device; a single short deep-sleep estimate may reflect staging error.",
            "Focus on getting sufficient sleep overall, not forcing a particular deep-sleep score.",
            STAGE_LIMIT,"NIH · Sleep phases and stages",STAGES);
        add("rem","REM sleep",
            "An estimate of the rapid-eye-movement stage, when the brain is active and dreams often occur.",
            "REM commonly occupies more of the later part of the night; stage durations vary across nights and individuals.",
            "Consider total sleep and schedule. A ring's single-night REM estimate cannot establish sleep quality.",
            "Give yourself enough time for a full night's sleep rather than chasing a specific REM percentage.",
            STAGE_LIMIT,"NIH · Sleep phases and stages",STAGES);
        add("awake","Awake during sleep",
            "Time the device classified as awake within a recorded sleep window.",
            "Brief awakenings between sleep cycles can be normal. The ring may miss quiet wakefulness or misclassify movement.",
            "Compare longer patterns with your own recollection of waking and how you feel the following day.",
            "Persistent difficulty staying asleep or daytime tiredness is worth discussing with your GP.",
            STAGE_LIMIT,"NHS inform · Insomnia",SLEEP);
        add("class","Class readings",
            "The class timer tracks active duration. Recorded BPM samples show the ring's estimates of heart rate during the session.",
            "Heart rate normally responds to activity and varies with intensity, medications, fitness and the type of class. Ordinary resting ranges do not apply during exercise.",
            "Compare the same class type, teaching/practice/participation mode and similar effort. Consider how you felt, breaks and recovery alongside numbers.",
            "For general adult activity guidance, the NHS suggests 150 minutes of moderate activity or 75 minutes of vigorous activity weekly, plus strengthening on at least two days. This is population guidance, not extra training to add to an already busy schedule.",
            "The average and highest observed sample may not reflect your time-weighted average or true maximum. Missing or delayed readings are not made up. Use symptoms and perceived effort, not the ring alone, to guide exercise.",
            "NHS · Physical activity guidelines",ACTIVITY);
    }
    static Entry get(String key){return ENTRIES.get(key);}
    static String context(String metric,String source,int count){
        if(count==0)return "No readings in this date range and source. Missing data is not zero.";
        if(metric.equals("heart"))return "These samples may include rest, exercise and sleep. The chart average is not a measured resting pulse.";
        if(metric.equals("oxygen"))return source.equals("Ring")?"The stored chart contains hourly low estimates; it does not show continuous oxygen levels.":"These are readings from the selected source, not the ring's stored hourly low summaries.";
        if(metric.equals("oxygen_max"))return "The highest reported estimates do not show whether values stayed high.";
        if(metric.equals("hrv")||metric.equals("stress"))return "Compare only like-for-like measurements; no validated healthy range for the ring index.";
        if(metric.equals("temperature"))return "Sensor temperature at the skin is not core body temperature.";
        if(metric.equals("steps")||metric.equals("distance"))return "Totals include recorded slots only. Incomplete sync or coverage affects totals.";
        return "Each recorded value is a device estimate. Missing nights are excluded from averages.";
    }
    static boolean total(String metric){return metric.equals("steps")||metric.equals("distance");}
    static Double observed(String metric,List<RingProtocol.Point> readings){
        double sum=0;int n=0;
        for(RingProtocol.Point p:readings)if(Double.isFinite(p.value)){sum+=p.value;n++;}
        return n==0?null:(total(metric)?sum:sum/n);
    }
}
