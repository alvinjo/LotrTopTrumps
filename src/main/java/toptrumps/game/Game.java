package toptrumps.game;

import toptrumps.deck.DeckManager;
import toptrumps.player.Player;

import java.util.*;
import java.util.concurrent.CyclicBarrier;

import static toptrumps.constants.Constants.*;

public class Game {

    private static CyclicBarrier barrier;
    private static List<Player> playerList;
    private static boolean[] activePlayers;
    private static int whosTurnIsIt;
    private static int roundNumber;

    public Game(int numOfPlayers){
        barrier = createBarrier(numOfPlayers);
        playerList = new ArrayList<>();
        activePlayers = new boolean[numOfPlayers];
        Arrays.fill(activePlayers, Boolean.TRUE);
        whosTurnIsIt = 0;
        roundNumber = -1; //waiting for logins also trips the barrier, which brings this to 0
    }

    private static CyclicBarrier createBarrier(int size){
        return new CyclicBarrier(size, Game::endRound);
    }

    //Everything that changes the state of the game happens here, while every player is
    //waiting at the barrier. Otherwise a slow thread could see the result of a round
    //before starting it, and leave the others waiting for it forever
    private static void endRound(){
        incrementRoundNumber();
        if(roundNumber > 0){ //0 means everyone has just logged in and has no cards yet
            getWhosTurnIsIt().playSelection();
            dropDisconnectedPlayers();
        }
        makeBarrierChanges();
    }

    private static void dropDisconnectedPlayers(){
        List<Player> dropped = new ArrayList<>();
        for (int i = 0; i < activePlayers.length; i++) {
            if(activePlayers[i] && !playerList.get(i).isConnected()){
                activePlayers[i] = false;
                dropped.add(playerList.get(i));
            }
        }

        List<Player> remaining = getActivePlayers();
        if(dropped.isEmpty() || remaining.isEmpty()){
            return;
        }
        for (Player p : dropped) {
            DeckManager.shareOutCards(p, remaining);
            remaining.forEach(r -> r.printOut(PLAYER_LEFT_MESSAGE(p.getUsername())));
        }
        if(!activePlayers[whosTurnIsIt]){
            incrementWhosTurnIsIt();
        }
    }

    public static void dealCards(){
        DeckManager.dealCards(playerList);
    }


    public static void displayWinnerOfRound(Player winner){
        List<Player> activePlayers = getActivePlayers();
        for (Player p : activePlayers) {
            if(p.equals(winner)){
                p.printOut(ROUND_WIN_MESSAGE);
            }else{
                p.printOut(ROUND_LOSE_MESSAGE(winner.getUsername()));
            }
        }
    }

    public static void displayDrawResult(){
        List<Player> activePlayers = getActivePlayers();
        activePlayers.forEach(p -> p.printOut(ROUND_DRAW_MESSAGE));
    }


    public static Player getWhosTurnIsIt() {
        return playerList.get(whosTurnIsIt);
    }


    public static void removeLosers(){
        List<Player> players = new ArrayList<>(playerList);
        for (int i = 0; i < players.size(); i++) {
            if(players.get(i).getDeck().size()==0){
                activePlayers[i] = false;
            }
        }
    }

    public static void incrementWhosTurnIsIt(){
        if(whosTurnIsIt + 1 == activePlayers.length){
            for (int i = 0; i < activePlayers.length; i++) {
                if(activePlayers[i]){
                    whosTurnIsIt = i;
                    break;
                }
            }
        }else{
            for (int i = whosTurnIsIt+1; i < activePlayers.length; i++) {
                if(activePlayers[i]){
                    whosTurnIsIt = i;
                    break;
                }else{
                    for (int j = 0; j < activePlayers.length; j++) {
                        if(activePlayers[j]){
                            whosTurnIsIt = j;
                            break;
                        }
                    }
                }
            }
        }
    }


    public static synchronized boolean addPlayerToList(Player player){
        if(playerList.size() == activePlayers.length){
            return false;
        }
        playerList.add(player);
        return true;
    }

    public static CyclicBarrier getBarrier() {
        return barrier;
    }

    private static void makeBarrierChanges(){
        int size = (int) getNumOfActivePlayers();
        if(size > 0 && size != barrier.getParties()){
            barrier = createBarrier(size);
        }
    }

    public static List<Player> getActivePlayers(){
        List<Player> active = new ArrayList<>();
        for (int i = 0; i < activePlayers.length; i++) {
            if(activePlayers[i]){
                active.add(playerList.get(i));
            }
        }
        return active;
    }

    public static long getNumOfActivePlayers(){
        int count = 0;
        for (boolean activePlayer : activePlayers) {
            if (activePlayer) {
                count++;
            }
        }
        return count;
    }

    public static boolean checkIfActive(Player player) {
        for (int i = 0; i < playerList.size(); i++) {
            if(playerList.get(i).equals(player)){
                return activePlayers[i];
            }
        }
        return false;
    }

    public static boolean roundLimitNotReached(){
        return roundNumber != ROUND_LIMIT;
    }

    private static void incrementRoundNumber(){
        roundNumber++;
    }

}