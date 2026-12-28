package toptrumps.player;

import toptrumps.game.*;
import toptrumps.deck.Card;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;
import java.util.concurrent.BrokenBarrierException;
import static toptrumps.constants.Constants.*;
import static toptrumps.game.Game.roundLimitNotReached;

public class Player implements Runnable {

    private List<Card> deck;
    private Socket socket;
    private Scanner in;
    private PrintWriter out;
    private String username;
    private boolean connected = true;
    private String[] selection; //attribute and condition picked this round

    public Player(Socket socket){
        this.socket = socket;
        try{
            in = new Scanner(socket.getInputStream());
            out = new PrintWriter(socket.getOutputStream(), true);
        }catch (IOException e){
            e.printStackTrace();
        }
    }

    public void run() {
        try{
            play();
        }finally{
            closeConnection();
        }
    }

    private void play(){
        if(!login()){
            return;
        }
        waitForOtherPlayers();
        Game.dealCards();
        displayCards();

        while(nobodyHasWonYet() && stillInTheGame() && roundLimitNotReached()){
            checkTurn();
            waitForOtherPlayers();
        }
        EndGame.messages(this);
    }

    private void closeConnection(){
        try{
            socket.close();
        }catch (IOException e){
            e.printStackTrace();
        }
    }

    private boolean login(){
        try{
            username = Input.login(in, out);
        }catch (NoSuchElementException e){ //disconnected before logging in
            return false;
        }
        if(!Game.addPlayerToList(this)){
            out.println(GAME_FULL_MESSAGE);
            return false;
        }
        return true;
    }

    private void displayCards(){
        deck.forEach(out::println);
    }

    private void checkTurn(){
        Player actingPlayer = Game.getWhosTurnIsIt();
        roundStartMessages(actingPlayer);

        if(actingPlayer.equals(this)){
            cardAttribSelection();
        }
    }

    private boolean stillInTheGame(){
        return Game.checkIfActive(this);
    }

    private boolean nobodyHasWonYet(){
        return Game.getNumOfActivePlayers() != 1;
    }

    private void roundStartMessages(Player actingPlayer){
        if(actingPlayer.equals(this)){
            myTurn();
        }else{
            notMyTurn(actingPlayer.getUsername());
        }
        howManyCards();
        displayCurrentCard();
    }

    private void myTurn(){
        out.println(MY_TURN);
    }

    private void notMyTurn(String actingPlayer){
        out.println(NOT_MY_TURN(actingPlayer));
    }

    private void howManyCards(){
        out.println(HOW_MANY_CARDS(deck.size()));
    }

    private void displayCurrentCard(){
        out.println("\n\r" + deck.get(0));
    }

    private void cardAttribSelection(){
        try{
            selection = Input.attribInput(in, out);
        }catch (NoSuchElementException e){ //disconnected, gets dropped at the end of the round
            connected = false;
        }
    }

    public void playSelection(){
        if(selection != null){
            battle(selection);
            selection = null;
        }
    }

    private void battle(String[] attributeAndCondition){
        Player winner = Battle.getWinnerOrDraw(attributeAndCondition);

        boolean someoneWon = winner != null;
        Battle.displayBattleResultTable(attributeAndCondition);
        if(someoneWon){
            Battle.transferCards(winner);
            winner.sendCardToBack();
            Game.displayWinnerOfRound(winner);
            Game.removeLosers();
            Game.incrementWhosTurnIsIt();
        }else{
            Battle.addCardsToPile();
            Game.displayDrawResult();
            Game.removeLosers();
            if(!Game.checkIfActive(this)){
                Game.incrementWhosTurnIsIt();
            }
        }
    }

    private void sendCardToBack(){
        deck.add(deck.get(0));
        deck.remove(0);
    }

    public void printOut(String s){
        out.println(s);
    }

    private void waitForOtherPlayers(){
        try{
            Game.getBarrier().await();
        } catch (InterruptedException | BrokenBarrierException e) {
            e.printStackTrace();
        }
    }

    public boolean isConnected(){
        return connected && !out.checkError();
    }

    public String getUsername() {
        return username;
    }

    public List<Card> getDeck() {
        return deck;
    }

    public void setDeck(List<Card> deck) {
        this.deck = deck;
    }

    public void addCard(Card card){
        List<Card> newDeck = new ArrayList<>(deck);
        newDeck.add(card);
        setDeck(newDeck);
    }

    @Override
    public String toString(){
        return "Username: " + username;
    }
}
